package cn.cgy.data.agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyMessageReaderTest {

    @Test
    void readsExistingMessageHistoryWithReasoningAndToolResponses() {
        String stored = """
                [{"role":"user","content":"查销售额"},
                 {"role":"assistant","content":"正在查询","reasoning_content":"先看表结构",
                  "tool_calls":[{"id":"call-1","type":"function","function":{"name":"listTables","arguments":"{}"}}]},
                 {"role":"tool","tool_call_id":"call-1","name":"listTables","content":"orders"},
                 {"role":"tool","tool_call_id":"call-2","name":"describeTables","content":"id,amount"},
                 {"role":"assistant","content":"销售额为 100"}]
                """;
        var messages = LegacyMessageReader.fromJson(stored);
        assertEquals(4, messages.size());
        AssistantMessage assistant = (AssistantMessage) messages.get(1);
        assertEquals("先看表结构", assistant.getMetadata().get("reasoningContent"));
        assertEquals("listTables", assistant.getToolCalls().getFirst().name());
        assertEquals(2, ((ToolResponseMessage) messages.get(2)).getResponses().size());
        assertEquals("销售额为 100", messages.get(3).getText());
    }

    @Test
    void skipsInvalidStoredJson() {
        assertTrue(LegacyMessageReader.fromJson("invalid").isEmpty());
    }
}
