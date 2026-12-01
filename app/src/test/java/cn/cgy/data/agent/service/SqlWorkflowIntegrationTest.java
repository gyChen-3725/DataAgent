package cn.cgy.data.agent.service;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.datascope.DataScopeResolver;
import cn.cgy.data.agent.common.enums.DataScope;
import cn.cgy.data.agent.controller.BirdEvalController;
import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SqlResult;
import cn.cgy.data.agent.service.bird.BirdEvalService;
import cn.cgy.data.agent.service.bird.BirdEvalToolFactory;
import cn.cgy.data.agent.service.permission.DefaultPermissionRule;
import cn.cgy.data.agent.service.permission.PermissionRuleRegistry;
import cn.cgy.data.agent.tools.BusinessSqlWorkflowTool;
import cn.cgy.data.agent.tools.ExecuteSqlTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class SqlWorkflowIntegrationTest {
    private final SqlWorkflow workflow = spy(new SqlWorkflow());
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void businessToolUsesExistingScopeAndReturnsOnlyMaskedResults() throws Exception {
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
        var executor = new ExecuteSqlTool(new SqlSafetyGuard(200, 3), resolver, rewriter, explain, runner, masker);
        ReflectionTestUtils.setField(executor, "dataPermissionEnabled", true);
        var catalog = new SchemaCatalogService();
        ReflectionTestUtils.setField(catalog, "schemaFile", "schema/data_agent-olist.yml");
        catalog.load();
        SqlWorkflow.Generator generate = (context, question) -> {
            assertThat(context).contains("GMV", "olist_orders");
            return new SqlWorkflow.Generation("SELECT customer_id FROM olist_orders", 20, 8);
        };
        var tool = new BusinessSqlWorkflowTool(workflow, catalog, executor, generate, "chat-fixture", 0);
        var callback = ToolCallbacks.from(tool)[0];
        var answer = mapper.readTree(callback.call("{\"question\":\"查询 GMV\",\"userId\":\"32\"}"));

        assertThat(answer.path("runId").asText()).isNotBlank();
        assertThat(answer.path("rows").get(0).path("customer_id").asText()).isEqualTo("********");
        assertThat(answer.path("sql").asText()).doesNotContain("dept_id");
        assertThat(tool.query("query", null).error()).isEqualTo("INVALID_REQUEST");
        verify(runner, times(1)).execute(anyString());
        verify(workflow).run(any(), any(), any(), any());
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
        verify(workflow).run(any(), any(), any(), any());
    }

    @Test
    void repeatedCandidateStopsWithoutExecutingItTwice() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var executions = new AtomicInteger();
        var result = workflow.run(new SqlWorkflow.Request("SQLite", "q0", "question", "", null, 2),
                () -> new SqlWorkflow.Context(schema, List.of()),
                (context, input) -> new SqlWorkflow.Generation("SELECT missing FROM scores", 10, 5),
                sql -> {
                    executions.incrementAndGet();
                    return new SqlWorkflow.Execution<>(sql, 0, false, null, "SQLITE_EXECUTION", "missing column");
                });
        assertThat(result.errorCode()).isEqualTo("REPEATED_SQL");
        assertThat(result.modelCalls()).isEqualTo(2);
        assertThat(result.inputTokens()).isEqualTo(20);
        assertThat(executions.get()).isEqualTo(1);
    }

    @Test
    void sqliteWorkflowRejectsMultipleStatementsAndAcceptsAnEmptyResult() {
        var schema = new Mschema("db", Map.of("scores", new Mschema.TableDef("", Map.of())), List.of());
        var request = new SqlWorkflow.Request("SQLite", "q0", "question", "", null, 2);
        var rejected = workflow.run(request, () -> new SqlWorkflow.Context(schema, List.of()),
                (context, question) -> new SqlWorkflow.Generation("SELECT 1; SELECT 2", 10, 8),
                sql -> { throw new AssertionError("Multiple statements must not reach the executor"); });
        assertThat(rejected.errorCode()).isEqualTo("INVALID_SQL_OUTPUT");

        String emptyQuery = "SELECT ';' WHERE 0; -- intentional empty result";
        var accepted = workflow.run(request, () -> new SqlWorkflow.Context(schema, List.of()),
                (context, question) -> new SqlWorkflow.Generation(emptyQuery, 10, 8),
                sql -> new SqlWorkflow.Execution<>(sql, 0, false, List.of(), null, null));
        assertThat(accepted.success()).isTrue();
        assertThat(accepted.execution().executedSql()).isEqualTo(emptyQuery);
        assertThat(accepted.modelCalls()).isEqualTo(1);
    }
}
