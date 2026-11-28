package cn.cgy.data.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.tool.ToolCallParam;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class AgentScopeToolAdapterTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void injectsTrustedIdentityAndHidesItFromModelSchema() throws Exception {
        ToolCallback callback = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name("executeSql").description("query")
                        .inputSchema("{\"type\":\"object\",\"properties\":{\"sql\":{\"type\":\"string\"},"
                                + "\"userId\":{\"type\":\"string\"}},\"required\":[\"sql\",\"userId\"]}")
                        .build();
            }

            @Override
            public String call(String input) {
                return input;
            }
        };
        AgentScopeToolAdapter adapter = new AgentScopeToolAdapter(callback, mapper, true);
        assertFalse(((Map<?, ?>) adapter.getParameters().get("properties")).containsKey("userId"));
        assertFalse(((java.util.List<?>) adapter.getParameters().get("required")).contains("userId"));

        ToolCallParam call = ToolCallParam.builder()
                .input(Map.of("sql", "SELECT 1", "userId", "forged"))
                .runtimeContext(RuntimeContext.builder().userId("42").sessionId("test").build())
                .build();
        String result = ((io.agentscope.core.message.TextBlock)
                adapter.callAsync(call).block().getOutput().getFirst()).getText();
        assertEquals("42", mapper.readTree(result).get("userId").asText());
        assertFalse(result.contains("forged"));
    }

    @Test
    void rejectsMissingIdentity() {
        ToolCallback callback = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name("executeSql").description("query")
                        .inputSchema("{\"type\":\"object\",\"properties\":{\"sql\":{\"type\":\"string\"}}}")
                        .build();
            }

            @Override
            public String call(String input) {
                throw new AssertionError("tool must not run");
            }
        };
        AgentScopeToolAdapter adapter = new AgentScopeToolAdapter(callback, mapper, true);
        ToolCallParam call = ToolCallParam.builder().input(Map.of("sql", "SELECT 1")).build();
        assertEquals(io.agentscope.core.message.ToolResultState.ERROR, adapter.callAsync(call).block().getState());
    }
}
