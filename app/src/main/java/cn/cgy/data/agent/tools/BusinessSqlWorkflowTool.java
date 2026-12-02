package cn.cgy.data.agent.tools;

import cn.cgy.data.agent.domain.dto.SqlDiagnostic;
import cn.cgy.data.agent.service.BusinessResultStore;
import cn.cgy.data.agent.service.SqlCatalog;
import cn.cgy.data.agent.service.SchemaCatalogService;
import cn.cgy.data.agent.service.SqlChecks;
import cn.cgy.data.agent.service.SqlWorkflow;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;
import java.util.Map;
import java.time.Duration;

/** Adapts a business question to the same SQL workflow used by BIRD. */
public class BusinessSqlWorkflowTool {
    private static final int PREVIEW_ROWS = 20;
    private static final String INSTRUCTIONS = """
            Use the business definitions in context and select only values requested by the user.
            Determine the output grain before joining. Avoid multiplying measures when joining detail tables.
            User and department permissions are applied by the executor. Do not add permission predicates.
            """;

    private final SqlWorkflow workflow;
    private final SchemaCatalogService catalog;
    private final ExecuteSqlTool executor;
    private final SqlWorkflow.Generator generator;
    private final String conversationId;
    private final int maxRepairs;
    private final Duration timeout;
    private final boolean secondCandidateEnabled;
    private final BusinessResultStore results;

    public BusinessSqlWorkflowTool(SqlWorkflow workflow, SchemaCatalogService catalog, ExecuteSqlTool executor,
                                   SqlWorkflow.Generator generator, String conversationId, int maxRepairs,
                                   Duration timeout) {
        this(workflow, catalog, executor, generator, conversationId, maxRepairs, timeout, false);
    }

    public BusinessSqlWorkflowTool(SqlWorkflow workflow, SchemaCatalogService catalog, ExecuteSqlTool executor,
                                   SqlWorkflow.Generator generator, String conversationId, int maxRepairs,
                                   Duration timeout, boolean secondCandidateEnabled) {
        this(workflow, catalog, executor, generator, conversationId, maxRepairs, timeout, secondCandidateEnabled,
                new BusinessResultStore());
    }

    public BusinessSqlWorkflowTool(SqlWorkflow workflow, SchemaCatalogService catalog, ExecuteSqlTool executor,
                                   SqlWorkflow.Generator generator, String conversationId, int maxRepairs,
                                   Duration timeout, boolean secondCandidateEnabled, BusinessResultStore results) {
        this.workflow = workflow;
        this.catalog = catalog;
        this.executor = executor;
        this.generator = generator;
        this.conversationId = conversationId;
        this.maxRepairs = maxRepairs;
        this.timeout = timeout;
        this.secondCandidateEnabled = secondCandidateEnabled;
        this.results = results;
    }

    @Tool(name = "queryBusinessData", description = "按自然语言需求查询业务库，返回经过权限与脱敏处理的结果。"
            + "提交完整的指标、时间范围、过滤条件、粒度和输出列要求。绘图或趋势分析时填 analysis，返回结果引用供下游使用。")
    public QueryAnswer query(
            @ToolParam(description = "完整的业务查询需求，以自然语言描述") String question,
            @ToolParam(description = "系统注入的登录用户身份", required = false) String userId,
            @ToolParam(description = "用户明确要求的输出列别名，按输出顺序填写，未明确指定时省略", required = false)
            List<String> expectedColumns,
            @ToolParam(description = "绘图或趋势分析的指标、粒度及实际单位。直接查询数据时省略", required = false)
            AnalysisRequest analysis) {
        if (question == null || question.isBlank() || userId == null || !userId.matches("[1-9][0-9]{0,18}")
                || analysis != null && !analysis.valid()
                || (expectedColumns != null && (expectedColumns.size() > 20 || expectedColumns.stream()
                .anyMatch(name -> name == null || name.isBlank() || name.length() > 120)))) {
            return new QueryAnswer(null, "INVALID_REQUEST", null, List.of(), List.of(), 0, false, List.of(), null);
        }
        var request = new SqlWorkflow.Request("MySQL", conversationId, question, INSTRUCTIONS, null, maxRepairs,
                timeout, expectedColumns, secondCandidateEnabled);
        var result = workflow.run(request, catalog::snapshot, generator, sql -> execute(sql, userId),
                (column, candidates) -> executor.probeVisibleValues(column.table(), column.name(), candidates, userId));
        if (!result.success()) {
            return new QueryAnswer(result.runId(), result.errorCode(), null, List.of(), List.of(), 0, false, List.of(), null);
        }
        var receipt = result.execution().result();
        var data = receipt.result();
        var metadata = analysis == null ? null : new BusinessResultStore.Metadata(analysis.metric(), analysis.grain(),
                analysis.unit(), catalog.glossary().stream()
                .filter(term -> SqlCatalog.normalize(analysis.metric()).equals(SqlCatalog.normalize(term.term())))
                .map(term -> term.description()).filter(java.util.Objects::nonNull).findFirst().orElse(null));
        var reference = results.store(conversationId, result.runId(), result.trace().catalogRevision(), receipt, metadata);
        if (analysis != null && reference == null) {
            return new QueryAnswer(result.runId(), "RESULT_REFERENCE_UNAVAILABLE", null, data.columns(), List.of(),
                    data.rowCount(), data.truncated(), result.selectedDiagnostics(), null);
        }
        int previewSize = Math.min(data.rows().size(), PREVIEW_ROWS);
        var warnings = result.selectedDiagnostics().stream()
                .filter(diagnostic -> diagnostic.severity() == SqlDiagnostic.Severity.WARNING).toList();
        return new QueryAnswer(result.runId(), null, result.candidateSql(), data.columns(),
                analysis == null ? data.rows().subList(0, previewSize) : List.of(), data.rowCount(),
                data.truncated() || analysis == null && previewSize < data.rowCount(), warnings, reference);
    }

    public QueryAnswer query(String question, String userId, List<String> expectedColumns) {
        return query(question, userId, expectedColumns, null);
    }

    private SqlWorkflow.Execution<ExecuteSqlTool.Execution> execute(String sql, String userId) {
        var execution = executor.executeReadOnly(sql, userId);
        if (execution.rejected()) {
            return new SqlWorkflow.Execution<>(null, 0, false, null, "QUERY_REJECTED",
                    new SqlDiagnostic("QUERY_POLICY_REJECTED", SqlDiagnostic.Severity.BLOCKED,
                            "Business query failed execution policy checks.", null), List.of());
        }
        var data = execution.result();
        return new SqlWorkflow.Execution<>(data.executedSql(), data.rowCount(), data.truncated(), execution,
                data.success() ? null : "QUERY_FAILED",
                data.success() ? null : SqlChecks.executionFailure("MySQL", data.error()), data.columns(),
                secondCandidateEnabled && data.success() && !data.truncated() ? data.rows().stream()
                        .map(row -> data.columns().stream().map(row::get).toList()).toList() : null);
    }

    public record AnalysisRequest(String metric, String grain, String unit) {
        private boolean valid() {
            return validLabel(metric) && validLabel(grain) && validLabel(unit);
        }

        private static boolean validLabel(String value) {
            return value != null && !value.isBlank() && value.length() <= 100;
        }
    }

    public record QueryAnswer(String runId, String error, String sql, List<String> columns,
                              List<Map<String, Object>> rows, long rowCount, boolean truncated,
                              List<SqlDiagnostic> warnings, BusinessResultStore.Reference result) { }
}
