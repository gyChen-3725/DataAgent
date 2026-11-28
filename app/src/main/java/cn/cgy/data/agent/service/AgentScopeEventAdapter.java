package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ThinkingBlockDeltaEvent;
import io.agentscope.core.event.ToolCallDeltaEvent;
import io.agentscope.core.event.ToolCallEndEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.GenerateReason;

import java.util.HashMap;
import java.util.Map;

/** Per-execution AgentScope event translator for the existing browser SSE contract. */
public final class AgentScopeEventAdapter {

    private final Map<String, StringBuilder> arguments = new HashMap<>();
    private final Map<String, StringBuilder> results = new HashMap<>();
    private final String conversationId;

    public AgentScopeEventAdapter(String conversationId) {
        this.conversationId = conversationId;
    }

    /** Returns null for framework lifecycle events that the browser does not display. */
    public ChatStreamEvent convert(AgentEvent event) {
        if (event instanceof TextBlockDeltaEvent e) {
            return ChatStreamEvent.text("Text", e.getDelta(), e.getSource());
        }
        if (event instanceof ThinkingBlockDeltaEvent e) {
            return ChatStreamEvent.text("Thinking", e.getDelta(), e.getSource());
        }
        if (event instanceof ToolCallDeltaEvent e) {
            arguments.computeIfAbsent(e.getToolCallId(), ignored -> new StringBuilder()).append(e.getDelta());
            return null;
        }
        if (event instanceof ToolCallEndEvent e) {
            StringBuilder args = arguments.remove(e.getToolCallId());
            return ChatStreamEvent.tool("ToolStart", browserToolName(e.getToolCallName()), e.getToolCallId(),
                    args == null ? "{}" : args.toString(), e.getSource());
        }
        if (event instanceof ToolResultTextDeltaEvent e) {
            results.computeIfAbsent(e.getToolCallId(), ignored -> new StringBuilder()).append(e.getDelta());
            return null;
        }
        if (event instanceof ToolResultEndEvent e) {
            StringBuilder output = results.remove(e.getToolCallId());
            return ChatStreamEvent.tool("ToolEnd", browserToolName(e.getToolCallName()), e.getToolCallId(),
                    output == null ? "" : output.toString(), e.getSource());
        }
        if (event instanceof AgentResultEvent e) {
            GenerateReason reason = e.getResult() == null ? null : e.getResult().getGenerateReason();
            if (reason == GenerateReason.INTERRUPTED || reason == GenerateReason.TOOL_SUSPENDED
                    || reason == GenerateReason.PERMISSION_ASKING) {
                return ChatStreamEvent.paused(Map.of("reason", reason.name()), e.getSource());
            }
            return ChatStreamEvent.complete(0, 0, conversationId, null, e.getSource());
        }
        return null;
    }

    private static String browserToolName(String name) {
        return "todo_write".equals(name) ? "TodoWrite" : name;
    }
}
