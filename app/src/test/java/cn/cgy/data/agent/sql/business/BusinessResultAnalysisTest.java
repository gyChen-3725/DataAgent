package cn.cgy.data.agent.sql.business;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.datascope.DataScopeResolver;
import cn.cgy.data.agent.common.enums.DataScope;
import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import cn.cgy.data.agent.sql.execution.DataScopeRewriter;
import cn.cgy.data.agent.sql.execution.ExplainPrecheckService;
import cn.cgy.data.agent.sql.execution.ReadOnlyQueryRunner;
import cn.cgy.data.agent.sql.execution.SensitiveFilter;
import cn.cgy.data.agent.sql.execution.SqlResult;
import cn.cgy.data.agent.sql.execution.SqlSafetyGuard;
import cn.cgy.data.agent.sql.execution.permission.DefaultPermissionRule;
import cn.cgy.data.agent.sql.execution.permission.PermissionRuleRegistry;
import cn.cgy.data.agent.sql.schema.SchemaCatalogService;
import cn.cgy.data.agent.sql.schema.SqlCatalog;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import cn.cgy.data.agent.tools.sql.BusinessResultAnalysisTool;
import cn.cgy.data.agent.tools.sql.BusinessSqlWorkflowTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class BusinessResultAnalysisTest {
    private static final String[] NATIONAL = ("136943.46 283561.69 425617.96 405848.61 582710.83 499652.24 "
            + "578753.73 661903.52 717102.72 764756.03 1172191.68 861526.77").split(" ");
    private static final String[] SOUTHEAST = ("82734.54 166907.70 269557.95 264134.51 358504.57 323530.59 "
            + "372343.22 402033.64 450358.79 475761.42 765979.06 576974.62").split(" ");
    private static final List<String> COLUMNS = List.of("month", "gmv");
    private static final String CHART_URL = "http://localhost:9000/charts/gmv.png?X-Amz-Signature=fixture";
    private static final String SQL = """
            SELECT DATE_FORMAT(o.order_purchase_timestamp, '%Y-%m') AS month, SUM(oi.price + oi.freight_value) AS gmv
            FROM olist_orders o JOIN olist_order_items oi ON o.order_id = oi.order_id
            WHERE o.order_purchase_timestamp >= '2017-01-01' AND o.order_purchase_timestamp < '2018-01-01'
              AND o.order_status NOT IN ('canceled', 'unavailable')
            GROUP BY month ORDER BY month
            """;

    private final DataScopeResolver resolver = mock(DataScopeResolver.class);
    private final ReadOnlyQueryRunner runner = mock(ReadOnlyQueryRunner.class);
    private final McpSyncClient charts = mock(McpSyncClient.class);
    private final Clock clock = mock(Clock.class);
    private final SchemaCatalogService catalog = spy(new SchemaCatalogService());
    private BusinessQueryService queryService;
    private BusinessResultAnalysisService analysisService;
    private BusinessSqlWorkflowTool query;
    private BusinessResultAnalysisTool analysis;

    @BeforeEach
    void setup() {
        when(clock.millis()).thenReturn(1_000L);
        var results = new BusinessResultStore(clock);
        when(resolver.resolve(1L)).thenReturn(new DataScopeContext(1L, DataScope.ALL, List.of()));
        when(resolver.resolve(2L)).thenReturn(new DataScopeContext(2L, DataScope.DEPT, List.of(404L)));
        var guard = new SqlSafetyGuard(200, 3);
        var rewriter = new DataScopeRewriter(new PermissionRuleRegistry(new DefaultPermissionRule(), List.of()));
        var explain = mock(ExplainPrecheckService.class);
        when(explain.check(anyString())).thenReturn(ExplainPrecheckService.PrecheckResult.allow());
        var executor = new BusinessQueryExecutor(guard, resolver, rewriter, explain, runner, mock(SensitiveFilter.class));
        ReflectionTestUtils.setField(executor, "dataPermissionEnabled", true);
        ReflectionTestUtils.setField(catalog, "schemaFile", "schema/data_agent-olist.yml");
        catalog.load();
        queryService = new BusinessQueryService(new SqlWorkflow(), catalog, executor, results, 2, 10, true);
        query = new BusinessSqlWorkflowTool(queryService, "conversation",
                (context, input) -> new SqlWorkflow.Generation(SQL, 20, 10));
        analysisService = new BusinessResultAnalysisService(results, catalog, executor, charts);
        analysis = new BusinessResultAnalysisTool(analysisService, "conversation");
        when(runner.execute(anyString())).thenAnswer(call -> {
            String sql = call.getArgument(0);
            boolean southeast = sql.contains("dept_id IN (404)");
            return SqlResult.ok(sql, COLUMNS, List.of(), sourceRows(southeast ? SOUTHEAST : NATIONAL), 12, false, 1);
        });
    }

    @Test
    void recentGmvGetsTheCatalogDateAnchorAndAnEmptyResultDoesNotTriggerRepair() {
        String question = "最近 30 天，按月展示";
        String candidate = SQL.replace(
                "o.order_purchase_timestamp >= '2017-01-01' AND o.order_purchase_timestamp < '2018-01-01'",
                "o.order_purchase_timestamp >= DATE_SUB((SELECT MAX(order_purchase_timestamp) FROM olist_orders), INTERVAL 30 DAY)");
        when(runner.execute(anyString())).thenAnswer(call ->
                SqlResult.ok(call.getArgument(0), COLUMNS, List.of(), List.of(), 0, false, 1));
        SqlWorkflow.Generator generator = mock(SqlWorkflow.Generator.class);
        when(generator.generate(anyString(), anyString(), any())).thenAnswer(call -> {
            assertThat(call.<String>getArgument(0))
                    .contains("时间锚点", "SELECT MAX(order_purchase_timestamp) FROM olist_orders",
                            "preserve the requested duration and unit", "Business definition: GMV", "freight_value")
                    .doesNotContain("NOW()", "rental_date", "INTERVAL 30 DAY");
            assertThat(call.<String>getArgument(1)).startsWith(question)
                    .contains("Metric: GMV", "Output grain: 月", "Expected unit: BRL");
            return new SqlWorkflow.Generation(candidate, 20, 10);
        });

        var answer = queryService.query("conversation", question, "1", COLUMNS, metadata(), generator);

        assertThat(answer.error()).isNull();
        assertThat(answer.rows()).isEmpty();
        assertThat(answer.rowCount()).isZero();
        assertThat(answer.warnings()).anyMatch(warning -> warning.rule().equals("EMPTY_RESULT"));
        verify(generator, times(1)).generate(anyString(), anyString(), any());
        verify(runner, times(1)).execute(anyString());
        verifyNoInteractions(charts);
    }

    @Test
    void olistSummaryAndChartShareAuthorizedSeriesAndChartRetryDoesNotQueryAgain() throws Exception {
        when(charts.callTool(any())).thenReturn(new McpSchema.CallToolResult(
                        List.of(new McpSchema.TextContent("temporary error")), true, null, Map.of()))
                .thenReturn(new McpSchema.CallToolResult(List.of(new McpSchema.TextContent(CHART_URL)), false, null, Map.of()));
        var callback = ToolCallbacks.from(query)[0];
        var national = new ObjectMapper().readTree(callback.call("""
                {"question":"画出 2017 年每月 GMV 趋势", "userId":"1", "expectedColumns":["month","gmv"],
                 "analysis":{"metric":"GMV","grain":"月","unit":"BRL"}}
                """));
        String nationalId = national.path("result").path("id").asText();
        assertThat(nationalId).isNotBlank();
        assertThat(national.path("rows").size()).isZero();
        var nationalSummary = analysis.summarize(nationalId, "month", "gmv", "1");
        assertSummary(nationalSummary, NATIONAL);
        assertThat(nationalSummary.metadata().definition()).contains("freight_value");
        assertThat(analysis.render(nationalId, "month", "gmv", "全国", "1").error()).isEqualTo("CHART_FAILED");
        assertThat(analysis.render(nationalId, "month", "gmv", "全国", "1").chartUrl()).isEqualTo(CHART_URL);
        assertThat(analysis.read(nationalId, "1").rows()).isEqualTo(sourceRows(NATIONAL));
        verify(runner, times(1)).execute(anyString());

        var southeast = query.query("画出 2017 年每月 GMV 趋势", "2", COLUMNS, metadata());
        assertThat(southeast.result().id()).isNotEqualTo(nationalId);
        assertSummary(analysis.summarize(southeast.result().id(), "month", "gmv", "2"), SOUTHEAST);
        assertThat(analysis.render(southeast.result().id(), "month", "gmv", "东南部", "2").chartUrl()).isEqualTo(CHART_URL);
        verify(runner, times(2)).execute(anyString());
        var calls = ArgumentCaptor.forClass(McpSchema.CallToolRequest.class);
        verify(charts, times(3)).callTool(calls.capture());
        assertChart(calls.getAllValues().get(0), NATIONAL);
        assertThat(calls.getAllValues().get(1)).isEqualTo(calls.getAllValues().get(0));
        assertChart(calls.getAllValues().get(2), SOUTHEAST);
    }

    @Test
    void referencesAreBoundToIdentityConversationScopeAndCatalog() {
        var original = query.query("monthly GMV", "1", COLUMNS, metadata()).result();
        var otherConversation = new BusinessResultAnalysisTool(analysisService, "another");
        assertThat(otherConversation.summarize(original.id(), "month", "gmv", "1").error()).isEqualTo("RESULT_UNAVAILABLE");
        assertThat(analysis.render(original.id(), "month", "gmv", null, "2").error()).isEqualTo("RESULT_UNAVAILABLE");
        when(resolver.resolve(1L)).thenReturn(new DataScopeContext(1L, DataScope.DEPT, List.of(404L)));
        assertThat(analysis.summarize(original.id(), "month", "gmv", "1").error()).isEqualTo("RESULT_STALE");
        var scoped = query.query("monthly GMV", "1", COLUMNS, metadata()).result();
        assertSummary(analysis.summarize(scoped.id(), "month", "gmv", "1"), SOUTHEAST);
        var snapshot = catalog.snapshot();
        doReturn(new SqlCatalog("new-revision", snapshot.source(), snapshot.schema(), snapshot.glossary(),
                snapshot.profiles(), snapshot.valueAliases())).when(catalog).snapshot();
        assertThat(analysis.render(scoped.id(), "month", "gmv", null, "1").error()).isEqualTo("RESULT_STALE");
        verifyNoInteractions(charts);
        verify(runner, times(2)).execute(anyString());
    }

    @Test
    void expiryAndIncompleteResultsDoNotReachTheChart() {
        var original = query.query("monthly GMV", "1", COLUMNS, metadata()).result();
        when(clock.millis()).thenReturn(original.expiresAtMillis());
        assertThat(analysis.summarize(original.id(), "month", "gmv", "1").error()).isEqualTo("RESULT_UNAVAILABLE");
        when(runner.execute(anyString())).thenReturn(SqlResult.ok(SQL, COLUMNS, List.of(), sourceRows(NATIONAL), 12, true, 1));
        var incomplete = query.query("monthly GMV", "1", COLUMNS, metadata()).result();
        assertThat(incomplete.complete()).isFalse();
        assertThat(analysis.render(incomplete.id(), "month", "gmv", null, "1").error()).isEqualTo("INCOMPLETE_RESULT");
        verifyNoInteractions(charts);
    }

    private static BusinessQueryService.AnalysisRequest metadata() {
        return new BusinessQueryService.AnalysisRequest("GMV", "月", "BRL");
    }

    private static List<Map<String, Object>> sourceRows(String[] amounts) {
        return IntStream.range(0, amounts.length).mapToObj(i -> Map.<String, Object>of(
                "month", "2017-%02d".formatted(i + 1), "gmv", amounts[i])).toList();
    }

    private static void assertSummary(BusinessResultAnalysisService.Summary summary, String[] amounts) {
        assertThat(summary.error()).isNull();
        assertThat(summary.pointCount()).isEqualTo(12);
        assertThat(summary.metadata().unit()).isEqualTo("BRL");
        assertThat(summary.first().value()).isEqualByComparingTo(amounts[0]);
        assertThat(summary.last().value()).isEqualByComparingTo(amounts[11]);
        assertThat(summary.max().label()).isEqualTo("2017-11");
        assertThat(summary.max().value()).isEqualByComparingTo(amounts[10]);
        assertThat(summary.sum()).isEqualByComparingTo(java.util.Arrays.stream(amounts).map(BigDecimal::new)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static void assertChart(McpSchema.CallToolRequest request, String[] amounts) {
        assertThat(request.name()).isEqualTo("generate_line_chart");
        assertThat(request.arguments().get("data")).isEqualTo(IntStream.range(0, amounts.length)
                .mapToObj(i -> Map.of("time", "2017-%02d".formatted(i + 1), "value", new BigDecimal(amounts[i]))).toList());
        assertThat(request.arguments().get("axisYTitle")).isEqualTo("GMV (BRL)");
    }
}
