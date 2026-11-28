package cn.cgy.data.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.message.ToolResultBlock;
import io.agentscope.core.tool.AgentTool;
import io.agentscope.core.tool.ToolCallParam;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.util.LinkedHashMap;
import java.util.Map;

/** Wraps existing Spring AI callbacks for AgentScope without changing business tools. */
public final class AgentScopeToolAdapter implements AgentTool {

    private final ToolCallback callback;
    private final ObjectMapper mapper;
    private final boolean injectUserId;
    private final Map<String, Object> parameters;

    public AgentScopeToolAdapter(ToolCallback callback, ObjectMapper mapper, boolean injectUserId) {
        this.callback = callback;
        this.mapper = mapper;
        this.injectUserId = injectUserId;
        Map<String, Object> schema;
        try {
            schema = mapper.readValue(callback.getToolDefinition().inputSchema(), new TypeReference<>() { });
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid tool schema: " + callback.getToolDefinition().name(), e);
        }
        if (injectUserId) {
            // Identity is trusted runtime data, never a model-controlled argument.
            Map<String, Object> publicSchema = new LinkedHashMap<>(schema);
            Object properties = publicSchema.get("properties");
            if (properties instanceof Map<?, ?> entries) {
                Map<String, Object> visible = new LinkedHashMap<>();
                entries.forEach((key, value) -> {
                    if (!"userId".equals(key)) visible.put(String.valueOf(key), value);
                });
                publicSchema.put("properties", visible);
            }
            Object required = publicSchema.get("required");
            if (required instanceof java.util.List<?> list) {
                publicSchema.put("required", list.stream().filter(name -> !"userId".equals(name)).toList());
            }
            schema = publicSchema;
        }
        this.parameters = Map.copyOf(schema);
    }

    @Override
    public String getName() {
        return callback.getToolDefinition().name();
    }

    @Override
    public String getDescription() {
        return callback.getToolDefinition().description();
    }

    @Override
    public Map<String, Object> getParameters() {
        return parameters;
    }

    @Override
    public Mono<ToolResultBlock> callAsync(ToolCallParam param) {
        return Mono.fromCallable(() -> {
            Map<String, Object> args = new LinkedHashMap<>(param.getInput());
            if (injectUserId) {
                String userId = param.getRuntimeContext() == null ? null : param.getRuntimeContext().getUserId();
                if (userId == null || userId.isBlank()) {
                    return ToolResultBlock.error("Missing authenticated user identity");
                }
                args.put("userId", userId);
            }
            return ToolResultBlock.text(callback.call(mapper.writeValueAsString(args)));
        }).subscribeOn(Schedulers.boundedElastic());
    }
}
