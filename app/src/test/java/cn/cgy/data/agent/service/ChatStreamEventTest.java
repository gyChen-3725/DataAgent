package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.event.TextBlockDeltaEvent;
import io.agentscope.core.event.ToolCallDeltaEvent;
import io.agentscope.core.event.ToolCallEndEvent;
import io.agentscope.core.event.ToolResultEndEvent;
import io.agentscope.core.event.ToolResultTextDeltaEvent;
import io.agentscope.core.message.AssistantMessage;
import io.agentscope.core.message.ToolResultState;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatStreamEventTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void keepsExistingFrontendEventFieldsAndRedisRoundTrip() throws Exception {
        ChatStreamEvent text = ChatStreamEvent.text("Text", "你好", null);
        String json = mapper.writeValueAsString(text);
        assertEquals("Text", mapper.readTree(json).get("type").asText());
        assertEquals("你好", mapper.readTree(json).get("content").asText());
        assertFalse(mapper.readTree(json).has("toolName"));
        assertEquals(text, mapper.readValue(json, ChatStreamEvent.class));

        ChatStreamEvent paused = ChatStreamEvent.paused(Map.of("reason", "USER_INTERRUPT", "sessionId", 7), null);
        assertTrue(mapper.readValue(mapper.writeValueAsString(paused), ChatStreamEvent.class).terminal());
        assertFalse(text.terminal());
    }

    @Test
    void translatesAgentScopeTextAndCompletion() {
        AgentScopeEventAdapter adapter = new AgentScopeEventAdapter("conversation-1");
        ChatStreamEvent text = adapter.convert(new TextBlockDeltaEvent("reply", "block", "hi"));
        assertEquals("Text", text.type());
        assertEquals("hi", text.content());
        ChatStreamEvent complete = adapter.convert(new AgentResultEvent(new AssistantMessage("done")));
        assertEquals("Complete", complete.type());
        assertEquals("conversation-1", complete.conversationId());
    }

    @Test
    void translatesAgentScopeToolArgumentsAndResults() {
        AgentScopeEventAdapter adapter = new AgentScopeEventAdapter("conversation-1");
        assertNull(adapter.convert(new ToolCallDeltaEvent("reply", "call-1", "listTables", "{\"a\":")));
        assertNull(adapter.convert(new ToolCallDeltaEvent("reply", "call-1", "listTables", "1}")));
        ChatStreamEvent start = adapter.convert(new ToolCallEndEvent("reply", "call-1", "listTables"));
        assertEquals("ToolStart", start.type());
        assertEquals("{\"a\":1}", start.arguments());
        assertNull(adapter.convert(new ToolResultTextDeltaEvent("reply", "call-1", "listTables", "ok")));
        ChatStreamEvent end = adapter.convert(new ToolResultEndEvent("reply", "call-1", "listTables",
                ToolResultState.SUCCESS));
        assertEquals("ToolEnd", end.type());
        assertEquals("ok", end.result());

        ChatStreamEvent todo = adapter.convert(new ToolCallEndEvent("reply", "call-2", "todo_write"));
        assertEquals("TodoWrite", todo.toolName());
    }
}
