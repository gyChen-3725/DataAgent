package cn.cgy.data.agent.sql.schema;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.datascope.DataScopeResolver;
import cn.cgy.data.agent.common.enums.DataScope;
import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import cn.cgy.data.agent.sql.execution.DataScopeRewriter;
import cn.cgy.data.agent.sql.execution.ExplainPrecheckService;
import cn.cgy.data.agent.sql.execution.ReadOnlyQueryRunner;
import cn.cgy.data.agent.sql.execution.SensitiveFilter;
import cn.cgy.data.agent.sql.execution.SqlResult;
import cn.cgy.data.agent.sql.execution.SqlSafetyGuard;
import cn.cgy.data.agent.sql.execution.permission.DefaultPermissionRule;
import cn.cgy.data.agent.sql.execution.permission.PermissionRuleRegistry;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SchemaLinkingTest {
    @Test
    void recallsEntityTableForRoleNotCoveredByStoredValueMatch() {
        var field = new Mschema.FieldDef("TEXT", false, true, "", List.of());
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        tables.put("posts", new Mschema.TableDef("", Map.of(
                "Title", field, "LastEditorUserId", field, "LastEditorDisplayName", field, "OwnerUserId", field)));
        tables.put("users", new Mschema.TableDef("", Map.of("Id", field, "DisplayName", field)));
        for (String name : List.of("comments", "votes", "tags")) {
            tables.put(name, new Mschema.TableDef("", Map.of()));
        }
        tables.put("badges", new Mschema.TableDef("", Map.of("Name", field)));
        var editor = new Mschema.FkDef("posts", "LastEditorUserId", "users", "Id");
        var owner = new Mschema.FkDef("posts", "OwnerUserId", "users", "Id");
        var catalog = new SqlCatalog("fixture", "fixture", new Mschema("community", tables, List.of(editor, owner)),
                List.of(), Map.of(new SqlCatalog.Column("badges", "Name"),
                        new SqlCatalog.ColumnProfile(1, 0, 1, null, List.of("Editor"))), Map.of());
        var context = SchemaLinker.link(catalog, "Give the view count of the post titled 'Synthetic Title' "
                        + "and the display name of its last editor.", (column, candidates) -> List.of());
        assertThat(context.schema().tables().keySet()).contains("posts", "users").doesNotContain("comments", "votes", "tags");
        assertThat(context.relations()).containsExactly(new SchemaLinker.RelationMatch(
                List.of(editor), List.of("DisplayName")));
        assertThat(SqlSchemaRenderer.render(context)).contains("posts.LastEditorUserId = users.Id provides users.DisplayName");
    }

    @Test
    void retryAddsAnOmittedTableFromTheFirstDraftWithinTheSameBudget() {
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        for (String name : List.of("books", "archived_tags", "orders", "reviews", "products", "items")) {
            tables.put(name, new Mschema.TableDef("", Map.of()));
        }
        SqlCatalog source = new SqlCatalog("fixture", "fixture", new Mschema("test", tables, List.of()),
                List.of(), Map.of(), Map.of());
        AtomicInteger calls = new AtomicInteger();
        var run = new SqlWorkflow().run(new SqlWorkflow.Request("SQLite", "repair", "List books", "", null, 1),
                () -> source, (prompt, question) -> {
                    if (calls.incrementAndGet() == 1) {
                        assertThat(prompt).doesNotContain("archived_tags");
                        return new SqlWorkflow.Generation("SELECT bad FROM archived_tags", 0, 0);
                    }
                    assertThat(prompt).contains("# archived_tags");
                    return new SqlWorkflow.Generation("SELECT title FROM archived_tags", 0, 0);
                }, sql -> sql.contains("bad")
                        ? new SqlWorkflow.Execution<>(sql, 0, false, null, "SQLITE_EXECUTION", "no such column: bad")
                        : new SqlWorkflow.Execution<>(sql, 0, false, List.of(), null, null));
        assertThat(run.success()).isTrue();
        assertThat(run.modelCalls()).isEqualTo(2);
    }

    @Test
    void sqliteSnapshotRecallsNormalizedValuesAndPreservesCompositeJoin(@TempDir Path directory) throws Exception {
        Path db = directory.resolve("fixture.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE books(book_id INTEGER PRIMARY KEY, released TEXT)");
            statement.execute("CREATE TABLE publishers(region TEXT, publisher_code TEXT, studio TEXT, "
                    + "PRIMARY KEY(region, publisher_code))");
            statement.execute("CREATE TABLE book_links(book_id INTEGER REFERENCES books(book_id), "
                    + "region TEXT, publisher_code TEXT, FOREIGN KEY(region, publisher_code) REFERENCES publishers)");
            for (int index = 1; index <= 4; index++) {
                statement.execute("CREATE TABLE decoy_" + index + "(irrelevant TEXT)");
            }
            statement.execute("INSERT INTO books VALUES (1, '2024-05-16')");
            statement.execute("INSERT INTO publishers VALUES ('US', 'A', 'Nova Studio')");
        }
        SqlCatalog catalog = SqliteSchemaProvider.catalog(db.toString());
        assertThat(SqliteSchemaProvider.catalog(db.toString())).isSameAs(catalog);
        var context = SchemaLinker.link(catalog, "List books for NOVA-STUDIO", (column, candidates) -> List.of());
        assertThat(context.schema().tables().keySet()).containsExactly("book_links", "books", "publishers");
        assertThat(context.values()).contains(new SqlCatalog.ValueMatch(
                new SqlCatalog.Column("publishers", "studio"), "Nova Studio", "SQLite bounded sample"));
        String prompt = SqlSchemaRenderer.render(context);
        assertThat(prompt)
                .contains("book_links.region = publishers.region AND book_links.publisher_code = publishers.publisher_code",
                        "sample date format: YYYY-MM-DD", "Nova Studio")
                .doesNotContain("decoy_");

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             var statement = connection.createStatement()) {
            statement.execute("UPDATE publishers SET studio = 'Other Studio'");
        }
        Files.setLastModifiedTime(db, FileTime.from(Instant.now().plusSeconds(2)));
        SqlCatalog refreshed = SqliteSchemaProvider.catalog(db.toString());
        assertThat(refreshed.revision()).isNotEqualTo(catalog.revision());
        assertThat(refreshed.valueIndex()).containsKey("other studio").doesNotContainKey("nova studio");
        Files.writeString(db, "invalid SQLite refresh fixture");
        Files.setLastModifiedTime(db, FileTime.from(Instant.now().plusSeconds(4)));
        assertThat(SqliteSchemaProvider.catalog(db.toString())).isSameAs(refreshed);
    }

    @Test
    void businessAliasOnlyEmitsValuesObservedInCurrentScope() {
        var catalog = new SchemaCatalogService();
        ReflectionTestUtils.setField(catalog, "schemaFile", "schema/data_agent-olist.yml");
        catalog.load();
        var resolver = mock(DataScopeResolver.class);
        when(resolver.resolve(32L)).thenReturn(new DataScopeContext(32L, DataScope.DEPT, List.of(404L)));
        when(resolver.resolve(33L)).thenReturn(new DataScopeContext(33L, DataScope.DEPT, List.of(405L)));
        var explain = mock(ExplainPrecheckService.class);
        when(explain.check(anyString())).thenReturn(ExplainPrecheckService.PrecheckResult.allow());
        var runner = mock(ReadOnlyQueryRunner.class);
        var rewriter = new DataScopeRewriter(new PermissionRuleRegistry(new DefaultPermissionRule(), List.of()));
        var executor = new BusinessQueryExecutor(new SqlSafetyGuard(200, 3), resolver, rewriter, explain, runner,
                mock(SensitiveFilter.class));
        ReflectionTestUtils.setField(executor, "dataPermissionEnabled", true);
        when(runner.execute(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            assertThat(sql).contains("dept_id IN", "'delivered'");
            List<Map<String, Object>> rows = sql.contains("IN (404)") ? List.of(Map.of("order_status", "delivered"))
                    : List.of();
            return SqlResult.ok(sql, List.of("order_status"), List.of(), rows, rows.size(), false, 1);
        });
        var first = SchemaLinker.link(catalog.snapshot(), "已妥投的订单数",
                (column, candidates) -> executor.probeVisibleValues(column.table(), column.name(), candidates, "32"));
        var second = SchemaLinker.link(catalog.snapshot(), "已妥投的订单数",
                (column, candidates) -> executor.probeVisibleValues(column.table(), column.name(), candidates, "33"));
        assertThat(first.values()).containsExactly(new SqlCatalog.ValueMatch(
                new SqlCatalog.Column("olist_orders", "order_status"), "delivered", "authorized database match"));
        assertThat(second.values()).isEmpty();
        ReflectionTestUtils.setField(executor, "dataPermissionEnabled", false);
        assertThat(executor.probeVisibleValues("olist_orders", "order_status", List.of("delivered"), "32")).isEmpty();
        verify(runner, times(2)).execute(anyString());
    }
}
