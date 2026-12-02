package cn.cgy.data.agent.sql.workflow;

import cn.cgy.data.agent.sql.schema.SchemaLinker;
import cn.cgy.data.agent.sql.schema.SqlCatalog;
import cn.cgy.data.agent.sql.schema.SqlSchemaRenderer;
import io.agentscope.core.message.SystemMessage;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.util.TablesNamesFinder;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Coordinates generation and execution through a caller-bound database policy. */
@Slf4j
@Service
public class SqlWorkflow {
    private static final Pattern FENCED = Pattern.compile(
            "(?is)^```(?:sql|sqlite|mysql)?[ \\t]*\\R(.*?)\\R```[ \\t]*$");
    private static final Pattern QUERY = Pattern.compile("(?is)^(?:SELECT|WITH)\\b.+");
    private static final Pattern SQLITE_TOKENS = Pattern.compile(
            "'(?:''|[^'])*'|\"(?:\"\"|[^\"])*\"|`(?:``|[^`])*`|\\[[^\\]]*]|--[^\\r\\n]*|/\\*[\\s\\S]*?\\*/|;");
    private static final Pattern SQL_TRAILING_COMMENTS = Pattern.compile("(?:\\s|--[^\\r\\n]*|/\\*[\\s\\S]*?\\*/)*");
    private static final String REPAIR_RULES = """

            Repair the reported diagnostic with the smallest change that satisfies the original request.
            Preserve the requested filters, date range, aggregation grain, join semantics, output columns and ordering.
            If the diagnostic implicates one of those clauses, correct that clause while preserving its intended meaning.
            """;

    public <T> Result<T> run(Request request, Supplier<SqlCatalog> loadCatalog,
                             Generator generate, Function<String, Execution<T>> execute) {
        return run(request, loadCatalog, generate, execute, (column, candidates) -> List.of());
    }

    public <T> Result<T> run(Request request, Supplier<SqlCatalog> loadCatalog,
                             Generator generate, Function<String, Execution<T>> execute,
                             SchemaLinker.ValueLookup lookup) {
        return runTimed(request, loadCatalog, generate, (sql, remaining) -> execute.apply(sql), lookup);
    }

    public <T> Result<T> runTimed(Request request, Supplier<SqlCatalog> loadCatalog,
                                  Generator generate, TimedExecutor<T> execute, SchemaLinker.ValueLookup lookup) {
        String runId = UUID.randomUUID().toString();
        Trace trace = new Trace(runId, request);
        long deadline = trace.start + request.timeout().toNanos();
        log.info("[sql-workflow] runId={} source={} subject={} stage=started",
                runId, request.dialect(), request.subject());
        String failure = "CONTEXT_FAILED";
        String sql = "";
        Generation generated = null;
        Set<String> evaluated = new HashSet<>();
        Set<SqlDiagnostic> repairHistory = new HashSet<>();
        try {
            SqlCatalog catalog = loadCatalog.get();
            if (catalog.schema().tables().isEmpty()) {
                return trace.finish(sql, null, "NO_SCHEMA", "NO_SCHEMA");
            }
            String grounding = request.question() + "\n" + Objects.toString(request.evidence(), "");
            if (request.analysis() != null) {
                grounding += "\n" + request.analysis().metric();
            }
            SchemaLinker.Context context = SchemaLinker.link(catalog, grounding, lookup);
            String instructions = render(request, context);
            trace.catalogRevision = catalog.revision();
            trace.contextChars = instructions.length();
            log.info("[sql-workflow] runId={} stage=context_ready catalog={} tables={}/{} valueHits={} chars={}",
                    runId, catalog.revision(), context.schema().tables().size(), catalog.schema().tables().size(),
                    context.values().size(), instructions.length());
            String task = taskInput(request);
            String question = task;
            while (true) {
                Duration remaining = timeRemaining(deadline);
                if (remaining.isZero()) {
                    return trace.finish(sql, null, "WORKFLOW_TIMEOUT", "WORKFLOW_TIMEOUT");
                }
                failure = "MODEL_FAILED";
                generated = null;
                String stageInstructions = trace.calls == 0 ? instructions : instructions + REPAIR_RULES;
                generated = trace.generate(generate, stageInstructions, question, remaining);
                failure = "INVALID_SQL_OUTPUT";
                sql = parseQuery(generated.sql(), request.dialect());
                if (!evaluated.add(sql.replaceFirst(";\\s*$", "").stripTrailing())) {
                    trace.add(sql, generated, null, List.of(terminal("REPEATED_SQL", "A previous SQL draft was repeated.")));
                    return trace.finish(sql, null, "REPEATED_SQL", "REPEATED_SQL");
                }
                log.info("[sql-workflow] runId={} stage=candidate_ready attempt={} sqlChars={}",
                        runId, trace.calls, sql.length());
                remaining = timeRemaining(deadline);
                if (remaining.isZero()) {
                    trace.add(sql, generated, null, List.of(terminal("WORKFLOW_TIMEOUT", "Time expired before execution.")));
                    return trace.finish(sql, null, "WORKFLOW_TIMEOUT", "WORKFLOW_TIMEOUT");
                }
                failure = "EXECUTION_FAILED";
                long executionStart = System.nanoTime();
                Execution<T> receipt = execute.execute(sql, remaining);
                long executionMs = Duration.ofNanos(System.nanoTime() - executionStart).toMillis();
                List<SqlDiagnostic> diagnostics = inspect(request, catalog, sql, receipt);
                trace.add(sql, generated, receipt.errorCode() == null ? receipt.rowCount() : null,
                        executionMs, diagnostics);
                generated = null;
                var problem = diagnostics.stream().filter(d -> d.severity() != SqlDiagnostic.Severity.WARNING)
                        .findFirst().orElse(null);
                String error = receipt.errorCode() != null ? receipt.errorCode() : problem == null ? null : problem.rule();
                if (error == null) {
                    if (request.secondCandidateEnabled() && trace.calls == 1 && receipt.rowCount() > 0) {
                        var grain = SqlGrainCheck.detect(request.question(), request.evidence(), sql, catalog);
                        if (grain != null) {
                            return compareCandidates(request, catalog, context, instructions, generate, execute,
                                    trace, deadline, sql, receipt, grain);
                        }
                    }
                    return trace.finish(sql, receipt, null, "SUCCEEDED");
                }
                if (timeRemaining(deadline).isZero()) {
                    return trace.finish(sql, receipt, error, "WORKFLOW_TIMEOUT");
                }
                if (problem == null || !problem.repairable()) {
                    return trace.finish(sql, receipt, error,
                            problem != null && problem.severity() == SqlDiagnostic.Severity.BLOCKED
                                    ? "POLICY_BLOCKED" : "NOT_REPAIRABLE");
                }
                if (!repairHistory.add(problem)) {
                    return trace.finish(sql, receipt, error, "REPEATED_DIAGNOSTIC");
                }
                if (trace.calls > request.maxRepairs()) {
                    return trace.finish(sql, receipt, error, "REPAIR_LIMIT");
                }
                log.info("[sql-workflow] runId={} stage=repair attempt={} rule={}", runId, trace.calls, problem.rule());
                SchemaLinker.Context expanded = SchemaLinker.expand(catalog, context, referencedTables(sql));
                if (expanded != context) {
                    context = expanded;
                    instructions = render(request, context);
                    log.info("[sql-workflow] runId={} stage=context_expanded tables={}",
                            runId, context.schema().tables().size());
                }
                question = repairInput(task, sql, problem);
            }
        } catch (RuntimeException e) {
            log.warn("[sql-workflow] runId={} stage={} exception={}", runId, failure,
                    e.getClass().getSimpleName());
            String stop = timeRemaining(deadline).isZero() ? "WORKFLOW_TIMEOUT" : failure;
            if (trace.calls > trace.attempts.size()) {
                String draft = generated == null ? null : generated.sql();
                trace.add(draft, generated, null, List.of(terminal(stop,
                        failure.equals("INVALID_SQL_OUTPUT") ? "Expected one SELECT or WITH statement."
                                : e.getClass().getSimpleName())));
            }
            return trace.finish(sql, null, stop, stop);
        }
    }

    private <T> Result<T> compareCandidates(Request request, SqlCatalog catalog, SchemaLinker.Context context,
                                             String instructions, Generator generate, TimedExecutor<T> execute,
                                             Trace trace, long deadline, String primarySql, Execution<T> primary,
                                             SqlGrainCheck.Evidence grain) {
        Generation draft = null;
        String phase = "ALTERNATE";
        try {
            Duration remaining = timeRemaining(deadline);
            if (remaining.isZero()) return trace.select(grain, "TIME_BUDGET", primarySql, primary, 1);
            log.info("[sql-workflow] runId={} stage=alternate trigger={}", trace.runId, grain.rule());
            draft = trace.generate(generate, instructions, taskInput(request) + "\n\n"
                    + "Before writing SQL, determine the output grain and aggregation key. " + grain.requirement()
                    + " Preserve every requested filter, output column and ordering requirement.\nPrevious SQL:\n"
                    + primarySql, remaining);
            String alternateSql = parseQuery(draft.sql(), request.dialect());
            if (sameDraft(primarySql, alternateSql)) {
                trace.add(phase, alternateSql, draft, null, null, List.of());
                return trace.select(grain, "SAME_SQL", primarySql, primary, 1);
            }
            remaining = timeRemaining(deadline);
            if (remaining.isZero()) {
                trace.add(phase, alternateSql, draft, null, null, List.of());
                return trace.select(grain, "TIME_BUDGET", primarySql, primary, 1);
            }
            long start = System.nanoTime();
            Execution<T> alternate = execute.execute(alternateSql, remaining);
            var diagnostics = inspect(request, catalog, alternateSql, alternate);
            trace.add(phase, alternateSql, draft, alternate.errorCode() == null ? alternate.rowCount() : null,
                    Duration.ofNanos(System.nanoTime() - start).toMillis(), diagnostics);
            if (timeRemaining(deadline).isZero()) return trace.select(grain, "TIME_BUDGET", primarySql, primary, 1);
            if (alternate.errorCode() != null || diagnostics.stream().anyMatch(d -> d.severity() != SqlDiagnostic.Severity.WARNING)
                    || primary.columns().size() != alternate.columns().size()
                    || primary.rowCount() > 0 && alternate.rowCount() == 0) {
                return trace.select(grain, "ALTERNATE_REJECTED", primarySql, primary, 1);
            }
            if (primary.comparisonRows() != null && Objects.equals(primary.comparisonRows(), alternate.comparisonRows())) {
                return trace.select(grain, "SAME_RESULT", primarySql, primary, 1);
            }
            if (SqlGrainCheck.detect(request.question(), request.evidence(), alternateSql, catalog) != null) {
                return trace.select(grain, "GRAIN_UNCHANGED", primarySql, primary, 1);
            }
            if (grain.supports(alternateSql) && grain.sameSourceConditions(primarySql, alternateSql)) {
                return trace.select(grain, "GRAIN_EVIDENCE", alternateSql, alternate, 2);
            }
            remaining = timeRemaining(deadline);
            if (remaining.isZero()) return trace.select(grain, "TIME_BUDGET", primarySql, primary, 1);
            draft = null;
            phase = "COMPARISON";
            String selector = "Choose the SQL that best answers the original question. Check its grain, filters, "
                    + "joins and output columns. Return exactly PRIMARY, ALTERNATE, or UNCERTAIN.\n"
                    + renderContext(request, context);
            draft = trace.generate(generate, selector, taskInput(request) + "\n\nGrain evidence:\n" + grain.requirement()
                    + "\n\nPRIMARY:\n" + primarySql + "\n\nALTERNATE:\n" + alternateSql, remaining);
            trace.add(phase, null, draft, null, null, List.of());
            if (timeRemaining(deadline).isZero()) return trace.select(grain, "TIME_BUDGET", primarySql, primary, 1);
            if ("ALTERNATE".equals(draft.sql().strip())) {
                return trace.select(grain, "MODEL_ALTERNATE", alternateSql, alternate, 2);
            }
            return trace.select(grain, "PRIMARY".equals(draft.sql().strip()) ? "MODEL_PRIMARY" : "INCONCLUSIVE",
                    primarySql, primary, 1);
        } catch (RuntimeException e) {
            if (trace.calls > trace.attempts.size()) {
                trace.add(phase, draft == null || "COMPARISON".equals(phase) ? null : draft.sql(), draft,
                        null, null, List.of(terminal(phase + "_FAILED", e.getClass().getSimpleName())));
            }
            return trace.select(grain, phase + "_FAILED", primarySql, primary, 1);
        }
    }

    private static boolean sameDraft(String left, String right) {
        return left.replaceFirst(";\\s*$", "").stripTrailing().equals(right.replaceFirst(";\\s*$", "").stripTrailing());
    }

    private static List<SqlDiagnostic> inspect(Request request, SqlCatalog catalog, String sql, Execution<?> receipt) {
        List<SqlDiagnostic> diagnostics = new ArrayList<>();
        if (receipt.diagnostic() != null) diagnostics.add(receipt.diagnostic());
        if (receipt.errorCode() == null) {
            diagnostics.addAll(SqlChecks.projection(request.expectedColumns(), receipt.columns()));
            diagnostics.addAll(SqlChecks.review(request.dialect(), sql, catalog, receipt.rowCount()));
        }
        return diagnostics;
    }

    public static Generator modelGenerator(Model model, double temperature, Duration timeout) {
        return new Generator() {
            @Override
            public Generation generate(String instructions, String question) {
                return generate(instructions, question, timeout);
            }

            @Override
            public Generation generate(String instructions, String question, Duration budget) {
                Duration limit = budget.compareTo(timeout) < 0 ? budget : timeout;
                var response = model.stream(List.of(new SystemMessage(instructions), new UserMessage(question)),
                                List.of(), GenerateOptions.builder().temperature(temperature).stream(false).build())
                        .blockLast(limit);
                if (response == null) {
                    throw new IllegalStateException("Model returned no response");
                }
                String sql = response.getContent().stream().filter(TextBlock.class::isInstance)
                        .map(TextBlock.class::cast).map(TextBlock::getText).collect(Collectors.joining());
                var usage = response.getUsage();
                return new Generation(sql, usage == null ? 0 : usage.getInputTokens(),
                        usage == null ? 0 : usage.getOutputTokens());
            }
        };
    }

    private static Duration timeRemaining(long deadline) {
        return Duration.ofNanos(Math.max(0, deadline - System.nanoTime()));
    }

    private static SqlDiagnostic terminal(String rule, String message) {
        return new SqlDiagnostic(rule, SqlDiagnostic.Severity.ERROR, message, null);
    }

    private static String parseQuery(String response, String dialect) {
        String text = response == null ? "" : response.strip();
        var fenced = FENCED.matcher(text);
        if (fenced.matches()) {
            text = fenced.group(1).strip();
        }
        if (!QUERY.matcher(text).matches()) {
            throw new IllegalArgumentException("Expected a SELECT or WITH query");
        }
        if ("SQLite".equals(dialect)) {
            var tokens = SQLITE_TOKENS.matcher(text);
            while (tokens.find()) {
                if (";".equals(tokens.group())
                        && !SQL_TRAILING_COMMENTS.matcher(text.substring(tokens.end())).matches()) {
                    throw new IllegalArgumentException("Expected exactly one SQLite query");
                }
            }
        }
        return text;
    }

    private static Set<String> referencedTables(String sql) {
        try {
            return new TablesNamesFinder<Void>().getTables(CCJSqlParserUtil.parse(sql));
        } catch (Exception ignored) {
            return Set.of();
        }
    }

    private static String render(Request request, SchemaLinker.Context context) {
        return request.instructions() + "\nReturn one executable " + request.dialect()
                + " SELECT or WITH query as plain SQL. Output no explanation.\n" + renderContext(request, context);
    }

    private static String taskInput(Request request) {
        var analysis = request.analysis();
        if (analysis == null) {
            return request.question();
        }
        return request.question() + """

                Analysis requirements from the caller. Use these labels to clarify the request. The original question
                controls explicit filters and dates, and the catalog controls business definitions.
                - Metric: %s
                - Output grain: %s
                - Expected unit: %s
                """.formatted(analysis.metric(), analysis.grain(), analysis.unit());
    }

    private static String repairInput(String task, String previousSql, SqlDiagnostic problem) {
        return "Original task:\n" + task + "\n\nPrevious SQL:\n" + previousSql
                + "\n\nDiagnostic:\nRule: " + problem.rule() + "\nDetail: " + problem.message()
                + "\nSuggested correction: " + problem.fix();
    }

    private static String renderContext(Request request, SchemaLinker.Context context) {
        StringBuilder out = new StringBuilder("\nDatabase schema:\n").append(SqlSchemaRenderer.render(context));
        if (request.evidence() != null && !request.evidence().isBlank()) {
            out.append("\n\nQuestion evidence:\n").append(request.evidence());
        }
        if (!request.expectedColumns().isEmpty()) {
            out.append("\n\nReturn these column aliases in order: ").append(String.join(", ", request.expectedColumns()));
        }
        return out.toString();
    }

    private static final class Trace {
        private final String runId;
        private final int maxRepairs;
        private final long timeoutMs;
        private final boolean secondCandidateEnabled;
        private final long start = System.nanoTime();
        private final List<SqlWorkflowTrace.Attempt> attempts = new ArrayList<>();
        private String catalogRevision;
        private int contextChars;
        private int calls;
        private long inputTokens;
        private long outputTokens;
        private SqlWorkflowTrace.Selection selection;

        private Trace(String runId, Request request) {
            this.runId = runId;
            this.maxRepairs = request.maxRepairs();
            this.timeoutMs = request.timeout().toMillis();
            this.secondCandidateEnabled = request.secondCandidateEnabled();
        }

        private void add(String sql, Generation generated, Long rows, List<SqlDiagnostic> diagnostics) {
            add(sql, generated, rows, null, diagnostics);
        }

        private void add(String sql, Generation generated, Long rows, Long executionMs,
                         List<SqlDiagnostic> diagnostics) {
            add(calls == 1 ? "PRIMARY" : "REPAIR", sql, generated, rows, executionMs, diagnostics);
        }

        private void add(String phase, String sql, Generation generated, Long rows, Long executionMs,
                         List<SqlDiagnostic> diagnostics) {
            attempts.add(new SqlWorkflowTrace.Attempt(calls, sql, generated == null ? 0 : generated.inputTokens(),
                    generated == null ? 0 : generated.outputTokens(), rows, executionMs, List.copyOf(diagnostics), phase));
        }

        private Generation generate(Generator generator, String instructions, String question, Duration remaining) {
            calls++;
            var draft = generator.generate(instructions, question, remaining);
            inputTokens += draft.inputTokens();
            outputTokens += draft.outputTokens();
            return draft;
        }

        private <T> Result<T> select(SqlGrainCheck.Evidence grain, String outcome, String sql,
                                      Execution<T> receipt, int attempt) {
            selection = new SqlWorkflowTrace.Selection(grain.rule(), outcome, attempt);
            log.info("[sql-workflow] runId={} stage=selection trigger={} outcome={} selectedAttempt={}",
                    runId, grain.rule(), outcome, attempt);
            return finish(sql, receipt, null, "SUCCEEDED");
        }

        private <T> Result<T> finish(String sql, Execution<T> receipt, String error, String stop) {
            var rules = attempts.stream().flatMap(attempt -> attempt.diagnostics().stream())
                    .map(SqlDiagnostic::rule).distinct().toList();
            log.info("[sql-workflow] runId={} stage=finished outcome={} modelCalls={} inputTokens={} outputTokens={} durationMs={} stop={} rules={}",
                    runId, error == null ? "OK" : error, calls, inputTokens, outputTokens,
                    Duration.ofNanos(System.nanoTime() - start).toMillis(), stop, rules);
            var detail = new SqlWorkflowTrace(runId, catalogRevision, contextChars, calls,
                    inputTokens, outputTokens, maxRepairs, timeoutMs, stop, List.copyOf(attempts), secondCandidateEnabled,
                    selection);
            return new Result<>(runId, sql, receipt, error, calls, inputTokens, outputTokens, detail);
        }
    }

    public record Request(String dialect, String subject, String question, String instructions, String evidence,
                          int maxRepairs, Duration timeout, List<String> expectedColumns, boolean secondCandidateEnabled,
                          AnalysisRequirements analysis) {
        public Request {
            maxRepairs = Math.clamp(maxRepairs, 0, 2);
            timeout = Duration.ofMillis(Math.clamp(timeout.toMillis(), 1L, Duration.ofMinutes(10).toMillis()));
            expectedColumns = expectedColumns == null ? List.of() : List.copyOf(expectedColumns);
        }

        public Request(String dialect, String subject, String question, String instructions, String evidence,
                       int maxRepairs, Duration timeout, List<String> expectedColumns, boolean secondCandidateEnabled) {
            this(dialect, subject, question, instructions, evidence, maxRepairs, timeout, expectedColumns,
                    secondCandidateEnabled, null);
        }

        public Request(String dialect, String subject, String question, String instructions, String evidence,
                       int maxRepairs, Duration timeout, List<String> expectedColumns) {
            this(dialect, subject, question, instructions, evidence, maxRepairs, timeout, expectedColumns, false);
        }

        public Request(String dialect, String subject, String question, String instructions, String evidence,
                       int maxRepairs) {
            this(dialect, subject, question, instructions, evidence, maxRepairs, Duration.ofMinutes(2), List.of());
        }
    }

    public record AnalysisRequirements(String metric, String grain, String unit) {
        public AnalysisRequirements {
            metric = singleLine(metric);
            grain = singleLine(grain);
            unit = singleLine(unit);
        }

        private static String singleLine(String value) {
            return value.replaceAll("\\R", " ").strip();
        }
    }

    public record Execution<T>(String executedSql, long rowCount, boolean truncated, T result, String errorCode,
                               SqlDiagnostic diagnostic, List<String> columns, List<List<Object>> comparisonRows) {
        public Execution(String executedSql, long rowCount, boolean truncated, T result, String errorCode,
                         SqlDiagnostic diagnostic, List<String> columns) {
            this(executedSql, rowCount, truncated, result, errorCode, diagnostic, columns, null);
        }
        public Execution(String executedSql, long rowCount, boolean truncated, T result, String errorCode,
                         String repairHint) {
            this(executedSql, rowCount, truncated, result, errorCode,
                    repairHint == null ? null : new SqlDiagnostic(errorCode, SqlDiagnostic.Severity.ERROR,
                            repairHint, "Correct the database error."), List.of());
        }
    }

    public record Result<T>(String runId, String candidateSql, Execution<T> execution, String errorCode,
                            int modelCalls, long inputTokens, long outputTokens, SqlWorkflowTrace trace) {
        public boolean success() {
            return errorCode == null;
        }

        public List<SqlDiagnostic> selectedDiagnostics() {
            if (trace.attempts().isEmpty()) return List.of();
            int index = trace.selection() == null ? trace.attempts().size() - 1 : trace.selection().selectedAttempt() - 1;
            return trace.attempts().get(index).diagnostics();
        }
    }

    public record Generation(String sql, int inputTokens, int outputTokens) { }

    @FunctionalInterface
    public interface Generator {
        Generation generate(String instructions, String question);

        default Generation generate(String instructions, String question, Duration remaining) {
            return generate(instructions, question);
        }
    }

    @FunctionalInterface
    public interface TimedExecutor<T> {
        Execution<T> execute(String sql, Duration remaining);
    }
}
