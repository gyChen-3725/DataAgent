package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.GlossaryDesc;
import io.agentscope.core.message.SystemMessage;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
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

    public <T> Result<T> run(Request request, Supplier<Context> loadContext,
                             Generator generate, Function<String, Execution<T>> execute) {
        String runId = UUID.randomUUID().toString();
        long start = System.nanoTime();
        log.info("[sql-workflow] runId={} source={} subject={} stage=started",
                runId, request.dialect(), request.subject());
        String failure = "CONTEXT_FAILED";
        String sql = "";
        int calls = 0;
        long inputTokens = 0;
        long outputTokens = 0;
        try {
            Context context = loadContext.get();
            if (context.schema().tables().isEmpty()) {
                return finish(runId, sql, null, "NO_SCHEMA", calls, inputTokens, outputTokens, start);
            }
            String instructions = render(request, context);
            log.info("[sql-workflow] runId={} stage=context_ready tables={} chars={}",
                    runId, context.schema().tables().size(), instructions.length());
            String question = request.question();
            while (true) {
                failure = "MODEL_FAILED";
                calls++;
                Generation generated = generate.generate(instructions, question);
                inputTokens += generated.inputTokens();
                outputTokens += generated.outputTokens();
                failure = "INVALID_SQL_OUTPUT";
                String candidate = parseQuery(generated.sql(), request.dialect());
                if (sql.equals(candidate)) {
                    return finish(runId, sql, null, "REPEATED_SQL", calls, inputTokens, outputTokens, start);
                }
                sql = candidate;
                log.info("[sql-workflow] runId={} stage=candidate_ready attempt={} sqlChars={}",
                        runId, calls, sql.length());
                failure = "EXECUTION_FAILED";
                Execution<T> receipt = execute.apply(sql);
                if (receipt.repairHint() == null || calls > request.maxRepairs()) {
                    return finish(runId, sql, receipt, receipt.errorCode(), calls, inputTokens, outputTokens, start);
                }
                log.info("[sql-workflow] runId={} stage=repair attempt={} rule={}",
                        runId, calls, receipt.errorCode());
                question = request.question() + "\n\nPrevious SQL:\n" + sql
                        + "\n\nDatabase diagnostic:\n" + receipt.repairHint()
                        + "\nFix that issue while preserving the original output requirements.";
            }
        } catch (RuntimeException e) {
            log.warn("[sql-workflow] runId={} stage={} exception={}", runId, failure,
                    e.getClass().getSimpleName());
            return finish(runId, sql, null, failure, calls, inputTokens, outputTokens, start);
        }
    }

    public static Generator modelGenerator(Model model, double temperature, Duration timeout) {
        return (instructions, question) -> {
            var response = model.stream(List.of(new SystemMessage(instructions), new UserMessage(question)),
                    List.of(), GenerateOptions.builder().temperature(temperature).stream(false).build())
                    .blockLast(timeout);
            if (response == null) {
                throw new IllegalStateException("Model returned no response");
            }
            String sql = response.getContent().stream().filter(TextBlock.class::isInstance)
                    .map(TextBlock.class::cast).map(TextBlock::getText).collect(Collectors.joining());
            var usage = response.getUsage();
            return new Generation(sql, usage == null ? 0 : usage.getInputTokens(),
                    usage == null ? 0 : usage.getOutputTokens());
        };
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

    private static String render(Request request, Context context) {
        StringBuilder out = new StringBuilder(request.instructions());
        out.append("\nReturn one executable ").append(request.dialect())
                .append(" SELECT or WITH query as plain SQL. Output no explanation.\n")
                .append("\nDatabase schema:\n").append(MschemaFormatter.formatAll(context.schema()));
        for (GlossaryDesc metric : context.glossary()) {
            out.append("\n\nBusiness definition: ").append(metric.term()).append(" — ")
                    .append(metric.description());
            if (metric.sqlFragment() != null && !metric.sqlFragment().isBlank()) {
                out.append("\nExample (adapt to the question):\n").append(metric.sqlFragment());
            }
        }
        if (request.evidence() != null && !request.evidence().isBlank()) {
            out.append("\n\nQuestion evidence:\n").append(request.evidence());
        }
        return out.toString();
    }

    private static <T> Result<T> finish(String runId, String sql, Execution<T> receipt,
                                        String errorCode, int calls, long inputTokens, long outputTokens, long start) {
        log.info("[sql-workflow] runId={} stage=finished outcome={} modelCalls={} inputTokens={} outputTokens={} durationMs={}",
                runId, errorCode == null ? "OK" : errorCode, calls,
                inputTokens, outputTokens,
                Duration.ofNanos(System.nanoTime() - start).toMillis());
        return new Result<>(runId, sql, receipt, errorCode, calls, inputTokens, outputTokens);
    }

    public record Request(String dialect, String subject, String question, String instructions, String evidence,
                          int maxRepairs) {
        public Request {
            maxRepairs = Math.clamp(maxRepairs, 0, 2);
        }
    }

    public record Context(Mschema schema, List<GlossaryDesc> glossary) { }

    public record Execution<T>(String executedSql, long rowCount, boolean truncated, T result, String errorCode,
                               String repairHint) { }

    public record Result<T>(String runId, String candidateSql, Execution<T> execution, String errorCode,
                            int modelCalls, long inputTokens, long outputTokens) {
        public boolean success() {
            return errorCode == null;
        }
    }

    public record Generation(String sql, int inputTokens, int outputTokens) { }

    @FunctionalInterface
    public interface Generator {
        Generation generate(String instructions, String question);
    }
}
