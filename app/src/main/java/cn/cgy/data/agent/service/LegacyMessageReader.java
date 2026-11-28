package cn.cgy.data.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Reads the OpenAI-style JSON stored in existing data_agent_session rows. */
public final class LegacyMessageReader {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger LOG = LoggerFactory.getLogger(LegacyMessageReader.class);

    private LegacyMessageReader() { }

    public static List<Message> fromJson(String json) {
        if (json == null || json.isBlank()) return List.of();
        try {
            List<Map<String, Object>> rows = MAPPER.readValue(json, new TypeReference<>() { });
            List<Message> messages = new ArrayList<>();
            List<ToolResponseMessage.ToolResponse> pendingTools = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                String role = text(row.get("role"));
                if ("tool".equals(role)) {
                    pendingTools.add(new ToolResponseMessage.ToolResponse(
                            text(row.get("tool_call_id")), text(row.get("name")), text(row.get("content"))));
                    continue;
                }
                flushTools(messages, pendingTools);
                String content = text(row.get("content"));
                if ("assistant".equals(role)) {
                    AssistantMessage.Builder builder = AssistantMessage.builder()
                            .content(content == null ? "" : content);
                    String reasoning = text(row.get("reasoning_content"));
                    if (reasoning != null && !reasoning.isEmpty()) {
                        builder.properties(Map.of("reasoningContent", reasoning));
                    }
                    List<AssistantMessage.ToolCall> calls = new ArrayList<>();
                    if (row.get("tool_calls") instanceof List<?> rawCalls) {
                        for (Object raw : rawCalls) {
                            if (!(raw instanceof Map<?, ?> call)) continue;
                            if (!(call.get("function") instanceof Map<?, ?> function)) continue;
                            String name = text(function.get("name"));
                            if (name == null) continue;
                            calls.add(new AssistantMessage.ToolCall(
                                    value(call.get("id"), ""), value(call.get("type"), "function"),
                                    name, value(function.get("arguments"), "{}")));
                        }
                    }
                    if (!calls.isEmpty()) builder.toolCalls(calls);
                    messages.add(builder.build());
                } else if ("system".equals(role)) {
                    messages.add(new SystemMessage(content == null ? "" : content));
                } else {
                    messages.add(new UserMessage(content == null ? "" : content));
                }
            }
            flushTools(messages, pendingTools);
            return messages;
        } catch (Exception e) {
            LOG.warn("Skipping invalid legacy conversation JSON: {}", e.getMessage());
            return List.of();
        }
    }

    private static void flushTools(List<Message> messages, List<ToolResponseMessage.ToolResponse> pending) {
        if (!pending.isEmpty()) {
            messages.add(ToolResponseMessage.builder().responses(List.copyOf(pending)).build());
            pending.clear();
        }
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static String value(Object value, String fallback) {
        String text = text(value);
        return text == null ? fallback : text;
    }
}
