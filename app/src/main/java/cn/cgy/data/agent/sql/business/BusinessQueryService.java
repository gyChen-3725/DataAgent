package cn.cgy.data.agent.sql.business;

import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import cn.cgy.data.agent.sql.schema.SchemaCatalogService;
import cn.cgy.data.agent.sql.schema.SqlCatalog;
import cn.cgy.data.agent.sql.workflow.SqlChecks;
import cn.cgy.data.agent.sql.workflow.SqlDiagnostic;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** Runs a business query and publishes the authorized result for downstream analysis. */
@Service
public class BusinessQueryService {
    private static final int PREVIEW_ROWS = 20;
    private static final String INSTRUCTIONS = """
            Use the business definitions in context and select only values requested by the user.
            For relative date ranges, use the date anchor supplied by the data catalog and preserve the requested duration and unit.
            Keep explicitly requested calendar dates.
            Determine the output grain before joining. Avoid multiplying measures when joining detail tables.
            User and department permissions are applied by the executor. Do not add permission predicates.
            """;

    private final SqlWorkflow workflow;
    private final SchemaCatalogService catalog;
    private final BusinessQueryExecutor executor;
    private final BusinessResultStore results;
    private final int maxRepairs;
    private final Duration timeout;
    private final boolean secondCandidateEnabled;

    public BusinessQueryService(SqlWorkflow workflow, SchemaCatalogService catalog, BusinessQueryExecutor executor,
                                BusinessResultStore results,
                                @Value("${data-agent.sql-workflow.max-repairs:0}") int maxRepairs,
                                @Value("${data-agent.sql-workflow.model-timeout-seconds:90}") int timeoutSeconds,
                                @Value("${data-agent.sql-workflow.second-candidate-enabled:false}") boolean secondCandidateEnabled) {
        this.workflow = workflow;
        this.catalog = catalog;
        this.executor = executor;
        this.results = results;
        this.maxRepairs = Math.clamp(maxRepairs, 0, 2);
        this.timeout = Duration.ofSeconds(timeoutSeconds);
        this.secondCandidateEnabled = secondCandidateEnabled;
    }

    public Duration timeout() {
        return timeout;
    }

    public QueryAnswer query(String conversationId, String question, String userId, List<String> expectedColumns,
                             AnalysisRequest analysis, SqlWorkflow.Generator generator) {
        if (question == null || question.isBlank() || userId == null || !userId.matches("[1-9][0-9]{0,18}")
                || analysis != null && !analysis.valid()
                || (expectedColumns != null && (expectedColumns.size() > 20 || expectedColumns.stream()
                .anyMatch(name -> name == null || name.isBlank() || name.length() > 120)))) {
            return new QueryAnswer(null, "INVALID_REQUEST", null, List.of(), List.of(), 0, false, List.of(), null);
        }
        var requirements = analysis == null ? null
                : new SqlWorkflow.AnalysisRequirements(analysis.metric(), analysis.grain(), analysis.unit());
        var request = new SqlWorkflow.Request("MySQL", conversationId, question, INSTRUCTIONS, null, maxRepairs,
                timeout, expectedColumns, secondCandidateEnabled, requirements);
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

    private SqlWorkflow.Execution<BusinessQueryExecutor.Execution> execute(String sql, String userId) {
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
