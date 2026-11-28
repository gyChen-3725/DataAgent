package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.domain.dto.BirdAgentOutput;
import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.domain.dto.BirdEvalResponse;
import cn.cgy.data.agent.prompt.BirdEvalPrompts;
import cn.cgy.data.agent.service.AgentScopeToolAdapter;
import cn.cgy.data.agent.service.bird.BirdEvalToolFactory.BirdToolBundle;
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

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * BIRD single-question evaluation service.
 *
 * <p>This service builds a separate AgentScope ReActAgent for the BIRD text-to-SQL task.
 * It must not share the production data-agent's SQL validation or permission
 * pipeline because BIRD compares the submitted SQL directly through its own
 * execution-result metric.</p>
 */
@Slf4j
@Service
public class BirdEvalService {

    private static final int DEFAULT_MAX_ROUNDS = 50;

    private final BirdEvalToolFactory toolFactory;
    private final ObjectMapper objectMapper;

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
    private Model chatModel;

    public BirdEvalService(BirdEvalToolFactory toolFactory, ObjectMapper objectMapper) {
        this.toolFactory = toolFactory;
        this.objectMapper = objectMapper;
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

        try {
            BirdAgentOutput output = callAgent(req, buildQuery(req));
            String sql = output.getSql() == null ? "" : output.getSql().trim();
            if (sql.isBlank()) {
                return fail(questionId, dbId, "agent returned blank SQL", start);
            }
            return new BirdEvalResponse(true, sql, null, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[bird-eval] agent execution failed | questionId={} err={}",
                    questionId, e.getMessage(), e);
            return fail(questionId, dbId, "agent execution failed: " + e.getMessage(), start);
        }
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
        BirdToolBundle bundle = toolFactory.create(req.sqlitePath(), buildReviewContext(req));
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

    private BirdAgentOutput callAgent(BirdEvalRequest req, String query) throws Exception {
        String json = Objects.requireNonNull(buildAgent(req)
                .call(query, BirdAgentOutput.class, RuntimeContext.empty()).block(),
                "AgentScope BIRD agent returned no response").getTextContent();
        return objectMapper.readValue(json, BirdAgentOutput.class);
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
