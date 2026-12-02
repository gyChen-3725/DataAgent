package cn.cgy.data.agent.sql.workflow;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.datascope.DataScopeResolver;
import cn.cgy.data.agent.common.enums.DataScope;
import cn.cgy.data.agent.controller.BirdEvalController;
import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.service.bird.BirdEvalService;
import cn.cgy.data.agent.service.bird.BirdEvalToolFactory;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.sql.business.BusinessQueryService;
import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService;
import cn.cgy.data.agent.sql.business.BusinessResultStore;
import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import cn.cgy.data.agent.sql.execution.DataScopeRewriter;
import cn.cgy.data.agent.sql.execution.ExplainPrecheckService;
import cn.cgy.data.agent.sql.execution.ReadOnlyQueryRunner;
import cn.cgy.data.agent.sql.execution.SensitiveFilter;
import cn.cgy.data.agent.sql.execution.SqlResult;
import cn.cgy.data.agent.sql.execution.SqlSafetyGuard;
import cn.cgy.data.agent.sql.execution.permission.DefaultPermissionRule;
import cn.cgy.data.agent.sql.execution.permission.PermissionRuleRegistry;
import cn.cgy.data.agent.sql.schema.Mschema;
import cn.cgy.data.agent.sql.schema.MschemaCacheService;
import cn.cgy.data.agent.sql.schema.SchemaCatalogService;
import cn.cgy.data.agent.sql.schema.SqlCatalog;
import cn.cgy.data.agent.tools.sql.BusinessResultAnalysisTool;
import cn.cgy.data.agent.tools.sql.BusinessSqlWorkflowTool;
import cn.cgy.data.agent.tools.sql.ExecuteSqlTool;
import cn.cgy.data.agent.tools.sql.LookupGlossaryTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import io.modelcontextprotocol.client.McpSyncClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SqlWorkflowIntegrationTest {
    private final SqlWorkflow workflow = spy(new SqlWorkflow());
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void businessToolsShareScopeAndReturnOnlyMaskedResults() throws Exception {
        var resolver = mock(DataScopeResolver.class);
        when(resolver.resolve(32L)).thenReturn(new DataScopeContext(32L, DataScope.DEPT, List.of(404L)));
        var rewriter = new DataScopeRewriter(new PermissionRuleRegistry(new DefaultPermissionRule(), List.of()));
        var explain = mock(ExplainPrecheckService.class);
        when(explain.check(anyString())).thenReturn(ExplainPrecheckService.PrecheckResult.allow());
        var runner = mock(ReadOnlyQueryRunner.class);
        var masker = mock(SensitiveFilter.class);
        when(runner.execute(anyString())).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            assertThat(sql).contains("olist_orders.dept_id IN (404)");
            var rows = List.<Map<String, Object>>of(new java.util.LinkedHashMap<>(Map.of("customer_id", "private")));
            return SqlResult.ok(sql, List.of("customer_id"), List.of(), rows, 1, false, 1);
        });
        doAnswer(call -> {
            List<Map<String, Object>> rows = call.getArgument(1);
            rows.getFirst().put("customer_id", "********");
            return null;
        }).when(masker).mask(any(), any());
        SqlWorkflow.Generator generate = (context, question) -> {
            assertThat(context).contains("GMV", "olist_orders");
            return new SqlWorkflow.Generation("SELECT customer_id FROM olist_orders", 20, 8);
        };
        new ApplicationContextRunner()
                .withUserConfiguration(BusinessQueryExecutor.class, ExecuteSqlTool.class, SchemaCatalogService.class,
                        BusinessQueryService.class, BusinessResultStore.class, BusinessResultAnalysisService.class)
                .withPropertyValues("data-agent.data-permission.enabled=true", "data-agent.schema.provider=yml")
                .withBean(SqlWorkflow.class, () -> workflow)
                .withBean(MschemaCacheService.class, () -> mock(MschemaCacheService.class))
                .withBean("chartMcpSyncClient", McpSyncClient.class, () -> mock(McpSyncClient.class))
                .withBean(SqlSafetyGuard.class, () -> new SqlSafetyGuard(200, 3))
                .withBean(DataScopeResolver.class, () -> resolver)
                .withBean(DataScopeRewriter.class, () -> rewriter)
                .withBean(ExplainPrecheckService.class, () -> explain)
                .withBean(ReadOnlyQueryRunner.class, () -> runner)
                .withBean(SensitiveFilter.class, () -> masker)
                .run(context -> {
                    var tool = new BusinessSqlWorkflowTool(context.getBean(BusinessQueryService.class), "chat-fixture",
                            generate);
                    var callback = ToolCallbacks.from(tool)[0];
                    assertThat(callback.getToolDefinition().name()).isEqualTo("queryBusinessData");
                    var answer = mapper.readTree(callback.call("{\"question\":\"查询 GMV\",\"userId\":\"32\"}"));

                    assertThat(answer.path("runId").asText()).isNotBlank();
                    assertThat(answer.path("rows").get(0).path("customer_id").asText()).isEqualTo("********");
                    assertThat(answer.path("sql").asText()).doesNotContain("dept_id");
                    assertThat(tool.query("query", null, null, null).error()).isEqualTo("INVALID_REQUEST");

                    var analysis = new BusinessResultAnalysisTool(context.getBean(BusinessResultAnalysisService.class),
                            "chat-fixture");
                    var callbacks = ToolCallbacks.from(analysis);
                    assertThat(callbacks).extracting(cb -> cb.getToolDefinition().name())
                            .containsExactlyInAnyOrder("readBusinessResult", "summarizeBusinessSeries", "renderBusinessTrend");
                    var read = Arrays.stream(callbacks).filter(cb -> cb.getToolDefinition().name().equals("readBusinessResult"))
                            .findFirst().orElseThrow();
                    String resultId = answer.path("result").path("id").asText();
                    var preview = mapper.readTree(read.call(mapper.writeValueAsString(Map.of("resultId", resultId, "userId", "32"))));
                    assertThat(preview.path("rows").get(0).path("customer_id").asText()).isEqualTo("********");

                    var glossary = LookupGlossaryTool.builder().terms(context.getBean(SchemaCatalogService.class).glossary())
                            .build();
                    assertThat(glossary.call("{\"term\":\" Revenue \"}")).contains("【术语】GMV", "freight_value");

                    var legacyCallback = ToolCallbacks.from(context.getBean(ExecuteSqlTool.class))[0];
                    var legacy = legacyCallback.call("{\"sql\":\"SELECT customer_id FROM olist_orders\",\"userId\":\"32\"}");
                    assertThat(legacy).contains("********", "olist_orders.dept_id IN (404)").doesNotContain("private");
                });
        verify(runner, times(2)).execute(anyString());
        verify(workflow).run(any(), any(), any(), any(), any());
    }

    @Test
    void birdControllerRepairsMissingColumnAndExportsUnmodifiedSql(@TempDir Path temp) throws Exception {
        Path db = temp.resolve("demo.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE scores(value INTEGER)");
            statement.execute("INSERT INTO scores VALUES (7)");
        }
        Model model = mock(Model.class);
        var calls = new AtomicInteger();
        when(model.stream(any(), any(), any())).thenAnswer(call -> {
            int attempt = calls.incrementAndGet();
            String sql = attempt == 1 ? "SELECT missing FROM scores" : "SELECT value FROM scores";
            return Flux.just(new ChatResponse("test", List.of(TextBlock.builder().text(sql).build()),
                    null, Map.of(), null));
        });
        var service = new BirdEvalService(new BirdEvalToolFactory(mapper), mapper, workflow);
        ReflectionTestUtils.setField(service, "chatModel", model);
        ReflectionTestUtils.setField(service, "workflowEnabled", true);
        ReflectionTestUtils.setField(service, "workflowRepairs", 2);
        ReflectionTestUtils.setField(service, "questionTimeoutSeconds", 5);
        var endpoint = new BirdEvalController(service);
        var answer = endpoint.question(new BirdEvalRequest("q0", "demo", "Show value", null, db.toString(), null));
        assertThat(answer.success()).isTrue();
        assertThat(answer.sql()).isEqualTo("SELECT value FROM scores");
        assertThat(calls.get()).isEqualTo(2);
        assertThat(answer.workflowTrace().stopReason()).isEqualTo("SUCCEEDED");
        assertThat(answer.workflowTrace().modelCalls()).isEqualTo(2);
        assertThat(answer.workflowTrace().attempts().getFirst().sql()).isEqualTo("SELECT missing FROM scores");
        assertThat(answer.workflowTrace().attempts().getFirst().diagnostics())
                .extracting(SqlDiagnostic::rule).containsExactly("SQL_SCHEMA_ERROR");
        assertThat(answer.workflowTrace().attempts().getLast().resultRows()).isEqualTo(1);
        verify(workflow).runTimed(any(), any(), any(), any(), any());

        calls.set(0);
        ReflectionTestUtils.setField(service, "workflowRepairs", 0);
        var failed = endpoint.question(new BirdEvalRequest("q0", "demo", "Show value", null, db.toString(), null));
        assertThat(failed.success()).isFalse();
        assertThat(failed.sql()).isEmpty();
        assertThat(failed.workflowTrace().stopReason()).isEqualTo("REPAIR_LIMIT");
        assertThat(failed.workflowTrace().attempts().getFirst().diagnostics().getFirst().message())
                .contains("no such column", "missing");
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void repeatedCandidateStopsWithoutExecutingItTwice() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var executions = new AtomicInteger();
        var result = workflow.run(new SqlWorkflow.Request("SQLite", "q0", "question", "", null, 2),
                () -> new SqlCatalog("test", "fixture", schema, List.of(), Map.of(), Map.of()),
                (context, input) -> new SqlWorkflow.Generation("SELECT missing FROM scores", 10, 5),
                sql -> {
                    executions.incrementAndGet();
                    return new SqlWorkflow.Execution<>(sql, 0, false, null, "SQLITE_EXECUTION", "missing column");
                });
        assertThat(result.errorCode()).isEqualTo("REPEATED_SQL");
        assertThat(result.trace().stopReason()).isEqualTo("REPEATED_SQL");
        assertThat(result.modelCalls()).isEqualTo(2);
        assertThat(result.inputTokens()).isEqualTo(20);
        assertThat(executions.get()).isEqualTo(1);
    }

    @Test
    void sqliteWorkflowRejectsMultipleStatementsAndAcceptsAnEmptyResult() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var request = new SqlWorkflow.Request("SQLite", "q0", "question", "", null, 2);
        var catalog = new SqlCatalog("test", "fixture", schema, List.of(), Map.of(), Map.of());
        var rejected = workflow.run(request, () -> catalog,
                (context, question) -> new SqlWorkflow.Generation("SELECT 1; SELECT 2", 10, 8),
                sql -> { throw new AssertionError("Multiple statements must not reach the executor"); });
        assertThat(rejected.errorCode()).isEqualTo("INVALID_SQL_OUTPUT");

        String emptyQuery = "SELECT ';' WHERE 0; -- intentional empty result";
        var accepted = workflow.run(request, () -> catalog,
                (context, question) -> new SqlWorkflow.Generation(emptyQuery, 10, 8),
                sql -> new SqlWorkflow.Execution<>(sql, 0, false, List.of(), null, null));
        assertThat(accepted.success()).isTrue();
        assertThat(accepted.execution().executedSql()).isEqualTo(emptyQuery);
        assertThat(accepted.modelCalls()).isEqualTo(1);
        assertThat(accepted.trace().attempts().getFirst().diagnostics())
                .extracting(SqlDiagnostic::rule).containsExactly("EMPTY_RESULT");
    }

    @Test
    void changedSqlWithTheSameDiagnosticStopsEarly() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var calls = new AtomicInteger();
        var result = workflow.run(new SqlWorkflow.Request("SQLite", "q0", "question", "", null, 2),
                () -> new SqlCatalog("test", "fixture", schema, List.of(), Map.of(), Map.of()),
                (context, input) -> new SqlWorkflow.Generation("SELECT missing FROM scores LIMIT "
                        + calls.incrementAndGet(), 10, 5),
                sql -> new SqlWorkflow.Execution<>(sql, 0, false, null, "SQLITE_EXECUTION",
                        SqlChecks.executionFailure("SQLite", "[SQLITE_ERROR] (no such column: missing)"), List.of()));
        assertThat(result.trace().stopReason()).isEqualTo("REPEATED_DIAGNOSTIC");
        assertThat(result.modelCalls()).isEqualTo(2);
    }

    @Test
    void workflowHonorsOrderedOutputAndStopsOnPolicyRejection() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var catalog = new SqlCatalog("test", "fixture", schema, List.of(), Map.of(), Map.of());
        String question = "Show score, then day from 2017, ordered by day";
        var request = new SqlWorkflow.Request("MySQL", "test", question, "", "The day column is an ISO date.", 2,
                Duration.ofSeconds(5), List.of("score", "day"), false,
                new SqlWorkflow.AnalysisRequirements("Score", "day", "points"));
        var rejected = workflow.run(request, () -> catalog,
                (context, input) -> new SqlWorkflow.Generation("SELECT score, day FROM scores", 10, 5),
                sql -> new SqlWorkflow.Execution<>(sql, 0, false, null, "QUERY_REJECTED",
                        new SqlDiagnostic("QUERY_POLICY_REJECTED", SqlDiagnostic.Severity.BLOCKED,
                                "Policy rejected the query.", null), List.of()));
        assertThat(rejected.trace().stopReason()).isEqualTo("POLICY_BLOCKED");
        assertThat(rejected.modelCalls()).isEqualTo(1);

        String queryBody = " FROM scores WHERE day >= '2017-01-01' AND day < '2018-01-01' ORDER BY day";
        String firstDraft = "SELECT day, score" + queryBody;
        String corrected = "SELECT score, day" + queryBody;
        var repaired = workflow.run(request, () -> catalog,
                (context, input) -> {
                    assertThat(context).contains("Return these column aliases in order: score, day",
                            "Question evidence:\nThe day column is an ISO date.");
                    assertThat(input).contains(question, "Metric: Score", "Output grain: day", "Expected unit: points");
                    if (input.contains("Diagnostic:")) {
                        assertThat(context).contains("smallest change", "filters, date range, aggregation grain",
                                "join semantics, output columns and ordering");
                        assertThat(input).contains("Original task:\n" + question, "Previous SQL:\n" + firstDraft,
                                "Rule: PROJECTION_ORDER", "Suggested correction:");
                        return new SqlWorkflow.Generation(corrected, 10, 5);
                    }
                    assertThat(context).doesNotContain("Repair the reported diagnostic");
                    return new SqlWorkflow.Generation(firstDraft, 10, 5);
                },
                sql -> new SqlWorkflow.Execution<>(sql, 1, false, null, null, null,
                        sql.startsWith("SELECT day") ? List.of("day", "score") : List.of("score", "day")));
        assertThat(repaired.success()).isTrue();
        assertThat(repaired.modelCalls()).isEqualTo(2);
        assertThat(repaired.candidateSql()).isEqualTo(corrected);
        assertThat(repaired.trace().attempts().getFirst().diagnostics())
                .extracting(SqlDiagnostic::rule).containsExactly("PROJECTION_ORDER");
    }

    @Test
    void mysqlPermissionErrorWithSyntaxSqlStateIsBlocked() throws SQLException {
        var source = mock(DataSource.class);
        when(source.getConnection()).thenThrow(new SQLException("SELECT command denied", "42000", 1142),
                new SQLException("You have an error in your SQL syntax", "42000", 1064));
        var runner = new ReadOnlyQueryRunner(source);
        var denied = SqlChecks.executionFailure("MySQL", runner.execute("SELECT id FROM scores").error());
        assertThat(denied.rule()).isEqualTo("DATABASE_PERMISSION_DENIED");
        assertThat(denied.repairable()).isFalse();
        var syntax = SqlChecks.executionFailure("MySQL", runner.execute("SELECT id FRO scores").error());
        assertThat(syntax.rule()).isEqualTo("SQL_SYNTAX_ERROR");
        assertThat(syntax.repairable()).isTrue();
    }

    @Test
    void joinFanoutIsAdvisory(@TempDir Path temp) throws Exception {
        Path db = temp.resolve("fanout.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE orders(id INTEGER PRIMARY KEY)");
            statement.execute("CREATE TABLE items(id INTEGER PRIMARY KEY, order_id INTEGER REFERENCES orders(id), price INTEGER)");
            statement.execute("CREATE TABLE payments(id INTEGER PRIMARY KEY, order_id INTEGER REFERENCES orders(id))");
            statement.execute("INSERT INTO orders VALUES (1)");
            statement.execute("INSERT INTO items VALUES (1, 1, 7)");
            statement.execute("INSERT INTO payments VALUES (1, 1), (2, 1)");
        }
        var executor = new SqliteQueryExecutor(db.toString());
        var result = workflow.run(new SqlWorkflow.Request("SQLite", "fanout", "Total item price", "", null, 2),
                () -> SqliteSchemaProvider.catalog(db.toString()),
                (context, input) -> new SqlWorkflow.Generation("""
                        SELECT SUM(i.price) FROM items i
                        JOIN orders o ON i.order_id = o.id JOIN payments p ON p.order_id = o.id
                        """, 10, 5),
                sql -> {
                    var receipt = executor.execute(sql);
                    assertThat(receipt.ok()).isTrue();
                    return new SqlWorkflow.Execution<>(sql, receipt.rowCount(), false, receipt, null, null);
                });
        assertThat(result.success()).isTrue();
        assertThat(result.execution().result().rows().getFirst().getFirst()).isEqualTo(14);
        assertThat(result.modelCalls()).isEqualTo(1);
        assertThat(result.trace().attempts().getFirst().diagnostics())
                .extracting(SqlDiagnostic::rule).containsExactly("JOIN_FANOUT");
    }
}
