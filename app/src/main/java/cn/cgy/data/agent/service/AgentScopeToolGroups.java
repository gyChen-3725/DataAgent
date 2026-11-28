package cn.cgy.data.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.tool.ToolGroupScope;
import io.agentscope.core.tool.Toolkit;
import org.springframework.ai.tool.ToolCallback;

final class AgentScopeToolGroups {

    private AgentScopeToolGroups() { }

    static void register(Toolkit toolkit, ObjectMapper mapper, String name, String description,
                         boolean identityRequired, ToolCallback... callbacks) {
        if (callbacks.length == 0) return;
        toolkit.createToolGroup(name, description, false, ToolGroupScope.META);
        for (ToolCallback callback : callbacks) {
            toolkit.registration()
                    .agentTool(new AgentScopeToolAdapter(callback, mapper, identityRequired))
                    .group(name)
                    .apply();
        }
    }
}
