package cn.cgy.data.agent.service;

import io.agentscope.core.message.AssistantMessage;
import io.agentscope.core.message.GenerateReason;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.state.JsonFileAgentStateStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentScopePauseTrackerTest {

    @TempDir Path directory;

    @Test
    void restoresPauseAfterRestartAndDiscardsOnlyTheInterruptMessage() {
        JsonFileAgentStateStore store = new JsonFileAgentStateStore(directory);
        AgentState state = AgentState.builder().userId("7").sessionId("conversation-1")
                .context(List.of(new UserMessage("原问题"),
                        new AssistantMessage("已中断").withGenerateReason(GenerateReason.INTERRUPTED)))
                .build();
        store.save("7", "conversation-1", "agent_state", state);

        AgentScopePauseTracker restarted = new AgentScopePauseTracker(new JsonFileAgentStateStore(directory));
        assertTrue(restarted.hasInterruptedState("conversation-1", "7"));
        assertFalse(restarted.hasInterruptedState("conversation-1", "8"));
        restarted.discard("conversation-1", "7");
        assertFalse(new AgentScopePauseTracker(new JsonFileAgentStateStore(directory))
                .hasInterruptedState("conversation-1", "7"));
        AgentState remaining = store.get("7", "conversation-1", "agent_state", AgentState.class).orElseThrow();
        assertEquals(1, remaining.getContext().size());
        assertEquals("原问题", remaining.getContext().getFirst().getTextContent());
    }
}
