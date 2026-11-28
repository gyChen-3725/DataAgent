package cn.cgy.data.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.model.ToolSchema;
import io.agentscope.core.tool.Toolkit;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentScopeToolGroupsTest {

    @Test
    void exposesBusinessToolOnlyAfterGroupActivation() {
        ToolCallback callback = new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return ToolDefinition.builder().name("listTables").description("list tables")
                        .inputSchema("{\"type\":\"object\",\"properties\":{}}")
                        .build();
            }

            @Override
            public String call(String input) {
                return "[]";
            }
        };
        Toolkit toolkit = new Toolkit();
        AgentScopeToolGroups.register(toolkit, new ObjectMapper(), "data_analysis",
                "database tools", false, callback);
        toolkit.registerMetaTool();

        assertTrue(names(toolkit).contains("reset_equipped_tools"));
        assertTrue(toolkit.getTool("reset_equipped_tools").getParameters().toString()
                .contains("data_analysis"));
        assertFalse(names(toolkit).contains("listTables"));

        toolkit.setActiveGroups(List.of("data_analysis"));
        assertTrue(names(toolkit).contains("listTables"));
    }

    private static List<String> names(Toolkit toolkit) {
        return toolkit.getToolSchemas().stream().map(ToolSchema::getName).toList();
    }
}
