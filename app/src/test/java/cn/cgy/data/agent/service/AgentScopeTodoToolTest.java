package cn.cgy.data.agent.service;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.model.Model;
import io.agentscope.core.tool.Toolkit;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AgentScopeTodoToolTest {

    @Test
    void taskListRegistersAgentScopeTodoTool() {
        try (ReActAgent agent = ReActAgent.builder().name("todo-test")
                .model(mock(Model.class)).toolkit(new Toolkit()).enableTaskList().build()) {
            assertTrue(agent.getToolkit().getToolNames().contains("todo_write"));
        }
    }
}
