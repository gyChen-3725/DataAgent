package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.domain.dto.BirdAgentOutput;
import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.domain.dto.BirdEvalResponse;
import cn.cgy.data.agent.prompt.BirdEvalPrompts;
import cn.cgy.data.agent.service.AgentScopeToolAdapter;
import cn.cgy.data.agent.service.bird.BirdEvalToolFactory.BirdToolBundle;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.sql.workflow.SqlChecks;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * BIRD single-question evaluation service.
 *
 * <p>The shared workflow uses a SQLite execution policy that preserves candidate
 * SQL for EX scoring. The legacy AgentScope route remains available for regression.</p>
 */
@Slf4j
@Service
public class BirdEvalService {

    private static final int DEFAULT_MAX_ROUNDS = 50;

    private final BirdEvalToolFactory toolFactory;
    private final ObjectMapper objectMapper;
    private final SqlWorkflow workflow;

    @Value("${data-agent.sql-workflow.bird-enabled:false}")
    private boolean workflowEnabled;
    @Value("${data-agent.sql-workflow.max-repairs:0}")
    private int workflowRepairs;
    @Value("${data-agent.sql-workflow.second-candidate-enabled:false}")
    private boolean secondCandidateEnabled;
    @Value("${data-agent.sql-workflow.bird-timeout-seconds:110}")
    private int workflowTimeoutSeconds = 110;

    @Value("${spring.ai.deepseek.base-url}")
    private String baseUrl;
    @Value("${spring.ai.deepseek.api-key}")
    private String apiKey;
    @Value("${spring.ai.deepseek.chat.options.model:deepseek-v4-pro}")
    private String model;
    @Value("${data-agent.bird-eval.temperature:0.0}")
    private double temperature;
    @Value("${data-agent.bird-eval.max-rounds:" + DEFAULT_MAX_ROUNDS + "}")
    private int defaultMaxRounds;
    @Value("${data-agent.bird-eval.question-timeout-seconds:420}")
    private int questionTimeoutSeconds;
    private Model chatModel;

    public BirdEvalService(BirdEvalToolFactory toolFactory, ObjectMapper objectMapper, SqlWorkflow workflow) {
        this.toolFactory = toolFactory;
        this.objectMapper = objectMapper;
        this.workflow = workflow;
    }

    @PostConstruct
    void init() {
        this.chatModel = buildChatModel();
        log.info("[bird-eval] initialized | model={}", model);
    }

    public BirdEvalResponse evalQuestion(BirdEvalRequest req) {
        long start = System.currentTimeMillis();
        BirdEvalResponse invalid = validateRequest(req, start);
        if (invalid != null) {
            return invalid;
        }
        String questionId = text(req.questionId());
        String dbId = text(req.dbId());

        if (workflowEnabled) {
            return evalWorkflow(req, start);
        }

        try {
            String sql = callAgent(req, buildQuery(req));
            if (sql.isBlank()) {
                return fail(questionId, dbId, "agent returned blank SQL", start);
            }
            log.info("[bird-eval] question completed | questionId={} dbId={} durationMs={}",
                    questionId, dbId, System.currentTimeMillis() - start);
            return new BirdEvalResponse(true, sql, null, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[bird-eval] agent execution failed | questionId={} err={}",
                    questionId, e.getMessage(), e);
            return fail(questionId, dbId, "agent execution failed: " + e.getMessage(), start);
        }
    }

    private BirdEvalResponse evalWorkflow(BirdEvalRequest req, long start) {
        Duration timeout = Duration.ofSeconds(workflowTimeoutSeconds);
        var input = new SqlWorkflow.Request("SQLite", text(req.questionId()), req.question(),
                BirdEvalPrompts.COMMON_INSTRUCTIONS, req.evidence(), workflowRepairs, timeout, List.of(), secondCandidateEnabled);
        var executor = new SqliteQueryExecutor(req.sqlitePath());
        var result = workflow.runTimed(input,
                () -> SqliteSchemaProvider.catalog(req.sqlitePath()),
                SqlWorkflow.modelGenerator(chatModel, temperature, input.timeout()),
                (sql, remaining) -> {
                    var observation = executor.execute(sql, remaining);
                    return new SqlWorkflow.Execution<>(sql, observation.rowCount(), observation.rowsTruncated(),
                            observation, observation.ok() ? null : "SQLITE_EXECUTION",
                            observation.ok() ? null : SqlChecks.executionFailure("SQLite", observation.error()),
                            observation.columns(), secondCandidateEnabled && observation.ok() && !observation.rowsTruncated()
                            ? observation.rows() : null);
                }, (column, candidates) -> List.of());
        if (!result.success()) {
            String error = result.errorCode() + " (runId=" + result.runId() + ")";
            log.warn("[bird-eval] workflow failed | questionId={} dbId={} error={}", req.questionId(), req.dbId(), error);
            return new BirdEvalResponse(false, "", error, System.currentTimeMillis() - start, result.trace());
        }
        log.info("[bird-eval] workflow completed | questionId={} dbId={} runId={}",
                req.questionId(), req.dbId(), result.runId());
        return new BirdEvalResponse(true, result.candidateSql(), null, System.currentTimeMillis() - start, result.trace());
    }

    public BirdEvalResponse evalBaseline(BirdEvalRequest req) {
        long start = System.currentTimeMillis();
        BirdEvalResponse invalid = validateRequest(req, start);
        if (invalid != null) {
            return invalid;
        }
        String questionId = text(req.questionId());
        String dbId = text(req.dbId());

        try {
            BeanOutputConverter<BirdAgentOutput> outputConverter =
                    new BeanOutputConverter<>(BirdAgentOutput.class, objectMapper);
            var response = Objects.requireNonNull(chatModel.stream(List.of(
                    new io.agentscope.core.message.SystemMessage(
                            buildBaselineInstructions(req, outputConverter.getFormat())),
                    new io.agentscope.core.message.UserMessage(buildQuery(req))), List.of(),
                    GenerateOptions.builder().temperature(temperature).stream(false).build()).blockLast(),
                    "AgentScope baseline returned no response");
            String content = response.getContent().stream()
                    .filter(TextBlock.class::isInstance).map(TextBlock.class::cast)
                    .map(TextBlock::getText).collect(Collectors.joining());
            BirdAgentOutput output = outputConverter.convert(content);
            String sql = output.getSql() == null ? "" : output.getSql().trim();
            if (sql.isBlank()) {
                return fail(questionId, dbId, "baseline returned blank SQL", start);
            }
            return new BirdEvalResponse(true, sql, null, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[bird-eval] baseline execution failed | questionId={} err={}",
                    questionId, e.getMessage(), e);
            return fail(questionId, dbId, "baseline execution failed: " + e.getMessage(), start);
        }
    }

    private ReActAgent buildAgent(BirdEvalRequest req) {
        BirdToolBundle bundle = toolFactory.create(req.sqlitePath(), buildReviewContext(req),
                text(req.questionId()), text(req.dbId()));
        Toolkit toolkit = new Toolkit();
        for (var callback : ToolCallbacks.from(bundle.listTablesTool(),
                bundle.describeTablesTool(), bundle.verifySqlTool())) {
            toolkit.registerAgentTool(new AgentScopeToolAdapter(callback, objectMapper, false));
        }
        return ReActAgent.builder()
                .name("bird-eval")
                .model(chatModel)
                .sysPrompt(buildInstructions(req))
                .toolkit(toolkit)
                .maxIters(resolveMaxRounds(req))
                .generateOptions(GenerateOptions.builder().temperature(temperature).build())
                .build();
    }

    private String callAgent(BirdEvalRequest req, String query) {
        String response = Objects.requireNonNull(buildAgent(req)
                .call(query, RuntimeContext.empty())
                .block(Duration.ofSeconds(questionTimeoutSeconds)),
                "AgentScope BIRD agent returned no response").getTextContent();
        try {
            return BirdSqlOutputParser.parse(response, objectMapper);
        } catch (IllegalArgumentException e) {
            log.warn("[bird-eval] invalid final output | questionId={} dbId={} chars={} prefix={}",
                    req.questionId(), req.dbId(), response == null ? 0 : response.length(),
                    outputPrefix(response));
            throw e;
        }
    }

    private static String outputPrefix(String response) {
        if (response == null) {
            return "";
        }
        String normalized = response.replaceAll("\\s+", " ").trim();
        return normalized.substring(0, Math.min(normalized.length(), 400));
    }

    private int resolveMaxRounds(BirdEvalRequest req) {
        return req.maxRounds() == null || req.maxRounds() <= 0
                ? defaultMaxRounds
                : req.maxRounds();
    }

    private BirdEvalResponse validateRequest(BirdEvalRequest req, long start) {
        if (req == null || req.question() == null || req.question().isBlank()) {
            return fail(text(req == null ? null : req.questionId()),
                    text(req == null ? null : req.dbId()), "question is blank", start);
        }
        if (req.sqlitePath() == null || req.sqlitePath().isBlank()) {
            return fail(text(req.questionId()), text(req.dbId()), "sqlitePath is blank", start);
        }
        return null;
    }

    private BirdEvalResponse fail(String questionId, String dbId, String error, long start) {
        log.warn("[bird-eval] questionId={} dbId={} failed: {}", questionId, dbId, error);
        return new BirdEvalResponse(false, "", error, System.currentTimeMillis() - start);
    }

    private String buildInstructions(BirdEvalRequest req) {
        return BirdEvalPrompts.COMMON_INSTRUCTIONS
                + "\n\n" + BirdEvalPrompts.AGENT_INSTRUCTIONS
                + "\n\n## Current database\n\nDatabase ID: "
                + text(req.dbId());
    }

    private String buildBaselineInstructions(BirdEvalRequest req, String structuredOutputFormat) {
        return BirdEvalPrompts.COMMON_INSTRUCTIONS
                + "\n\n" + BirdEvalPrompts.BASELINE_INSTRUCTIONS
                + "\n\n## Current database\n\nDatabase ID: "
                + text(req.dbId())
                + "\n\n## Complete schema\n\n"
                + toolFactory.describeAllTables(req.sqlitePath())
                + "\n\n## Structured output\n\n"
                + structuredOutputFormat;
    }

    private String buildReviewContext(BirdEvalRequest req) {
        return "Question: " + req.question() + "\nEvidence: "
                + (req.evidence() == null || req.evidence().isBlank() ? "(none)" : req.evidence());
    }

    private String buildQuery(BirdEvalRequest req) {
        String evidence = req.evidence() == null || req.evidence().isBlank()
                ? "(none)"
                : req.evidence();
        return """
                Generate one SQLite SELECT/WITH query for the following BIRD question.
                
                Question:
                %s
                
                Evidence:
                %s
                """.formatted(req.question(), evidence);
    }

    private Model buildChatModel() {
        return OpenAIChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(model)
                .stream(false)
                .build();
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
