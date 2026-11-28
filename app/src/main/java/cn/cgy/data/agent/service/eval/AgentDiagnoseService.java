package cn.cgy.data.agent.service.eval;

import cn.cgy.data.agent.domain.dto.AgentDiagnoseOutput;
import cn.cgy.data.agent.domain.dto.AgentDiagnoseRequest;
import cn.cgy.data.agent.domain.dto.AgentDiagnoseResponse;
import cn.cgy.data.agent.prompt.AgentDiagnosePrompts;
import cn.cgy.data.agent.service.AgentScopeToolAdapter;
import cn.cgy.data.agent.tools.eval.TraceQueryTools;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.model.GenerateOptions;
import io.agentscope.core.tool.Toolkit;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.Objects;
import java.util.UUID;

/**
 * 问题诊断服务：判错之后起一个带 trace 工具的 ReactAgent 定位问题。
 *
 * <p>与裁判（AgentEvalJudgeService，裸大模型只比对结果）互补：诊断 Agent 关注执行过程，
 * 注入三个 trace 查询工具（全貌/单轮/首现），找到第一次出错的轮次并归因到
 * 模型能力/提示词/工具/框架四类。结构化输出使用 AgentScope 类型约束。
 *
 * <p>每次诊断使用独立的 AgentScope session ID，避免多个评测请求共享上下文。
 */
@Slf4j
@Service
public class AgentDiagnoseService {

    private static final int MAX_ROUNDS = 50;

    private final ObjectMapper objectMapper;
    private final TraceQueryTools traceQueryTools;

    @Value("${spring.ai.deepseek.base-url}")
    private String baseUrl;
    @Value("${spring.ai.deepseek.api-key}")
    private String apiKey;
    @Value("${spring.ai.deepseek.chat.options.model}")
    private String model;

    private ReActAgent diagnoseAgent;

    public AgentDiagnoseService(ObjectMapper objectMapper,
                                TraceQueryTools traceQueryTools) {
        this.objectMapper = objectMapper;
        this.traceQueryTools = traceQueryTools;
    }

    @PostConstruct
    void init() {
        var chatModel = OpenAIChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(model)
                .stream(false)
                .build();

        String instructions = AgentDiagnosePrompts.DIAGNOSE_INSTRUCTIONS;
        Toolkit toolkit = new Toolkit();
        for (var callback : ToolCallbacks.from(traceQueryTools)) {
            toolkit.registerAgentTool(new AgentScopeToolAdapter(callback, objectMapper, false));
        }
        this.diagnoseAgent = ReActAgent.builder()
                .name("trace-diagnose")
                .description("评测问题诊断：沿 trace 定位根源错误点并归因")
                .model(chatModel)
                .sysPrompt(instructions)
                .toolkit(toolkit)
                .maxIters(MAX_ROUNDS)
                .generateOptions(GenerateOptions.builder().temperature(0.0).build())
                .build();
        log.info("[agent-eval] diagnose agent initialized | model={} | maxRounds={}", model, MAX_ROUNDS);
    }

    public AgentDiagnoseResponse diagnose(AgentDiagnoseRequest req) {
        long start = System.currentTimeMillis();
        if (req == null || isBlank(req.conversationId())) {
            return fail(null, "conversationId 不能为空", start);
        }
        try {
            String query = AgentDiagnosePrompts.DIAGNOSE_USER_TEMPLATE.formatted(
                    req.conversationId(),
                    nz(req.question()), nz(req.goldAnswer()),
                    nz(req.agentAnswer()), nz(req.judgeReason()));

            RuntimeContext context = RuntimeContext.builder()
                    .userId("diagnose")
                    .sessionId(UUID.randomUUID().toString())
                    .build();
            String json = Objects.requireNonNull(diagnoseAgent
                    .call(query, AgentDiagnoseOutput.class, context).block(),
                    "AgentScope diagnose agent returned no response").getTextContent();
            AgentDiagnoseOutput out = objectMapper.readValue(json, AgentDiagnoseOutput.class);
            if (isBlank(out.getAttribution())) {
                return fail(req.conversationId(),
                        "诊断输出不完整（attribution 为空）：" + snippet(json), start);
            }
            log.info("[agent-eval] diagnose | conversationId={} root={}/{} attribution={} durationMs={}",
                    req.conversationId(), out.getRootSessionId(), out.getRootRound(),
                    out.getAttribution(), System.currentTimeMillis() - start);
            return new AgentDiagnoseResponse(true, req.conversationId(),
                    text(out.getRootSessionId()), out.getRootRound(),
                    text(out.getAttribution()), text(out.getEvidence()),
                    text(out.getAnalysis()), text(out.getSuggestion()),
                    null, System.currentTimeMillis() - start);
        } catch (Exception e) {
            log.warn("[agent-eval] diagnose failed | conversationId={} err={}",
                    req.conversationId(), e.getMessage(), e);
            return fail(req.conversationId(), "diagnose failed: " + e.getMessage(), start);
        }
    }

    private AgentDiagnoseResponse fail(String conversationId, String error, long start) {
        return new AgentDiagnoseResponse(false, conversationId, null, null,
                null, null, null, null, error, System.currentTimeMillis() - start);
    }

    private static String nz(String value) {
        return value == null ? "（未提供）" : value;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String snippet(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > 300 ? text.substring(0, 300) : text;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
