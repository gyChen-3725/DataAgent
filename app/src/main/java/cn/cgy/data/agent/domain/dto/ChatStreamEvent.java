package cn.cgy.data.agent.domain.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/** Stable SSE payload independent of the agent runtime. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatStreamEvent(
        String type,
        String content,
        String toolName,
        String toolCallId,
        String arguments,
        String result,
        String code,
        String message,
        String detail,
        Map<String, Object> state,
        Long totalPromptTokens,
        Long totalCompletionTokens,
        String conversationId,
        Long sessionId,
        Object source) {

    public static ChatStreamEvent text(String type, String content, Object source) {
        return new ChatStreamEvent(type, content, null, null, null, null, null, null, null,
                null, null, null, null, null, source);
    }

    public static ChatStreamEvent tool(String type, String name, String id, String value, Object source) {
        return new ChatStreamEvent(type, null, name, id,
                "ToolStart".equals(type) ? value : null,
                "ToolEnd".equals(type) ? value : null,
                null, null, null, null, null, null, null, null, source);
    }

    public static ChatStreamEvent paused(Map<String, Object> state, Object source) {
        return new ChatStreamEvent("Paused", null, null, null, null, null, null, null, null,
                state, null, null, null, null, source);
    }

    public static ChatStreamEvent error(String code, String message, String detail, Object source) {
        return new ChatStreamEvent("Error", null, null, null, null, null, code, message, detail,
                null, null, null, null, null, source);
    }

    public static ChatStreamEvent complete(long promptTokens, long completionTokens,
                                           String conversationId, Long sessionId, Object source) {
        return new ChatStreamEvent("Complete", null, null, null, null, null, null, null, null,
                null, promptTokens, completionTokens, conversationId, sessionId, source);
    }

    public boolean terminal() {
        return "Complete".equals(type) || "Paused".equals(type) || "Error".equals(type);
    }
}
