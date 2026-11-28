package cn.cgy.data.agent.service;

import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.event.AgentResultEvent;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.message.UserMessage;
import io.agentscope.core.message.Msg;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import io.agentscope.core.state.InMemoryAgentStateStore;
import io.agentscope.core.state.AgentState;
import io.agentscope.harness.agent.HarnessAgent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentScopeHarnessCompatibilityTest {

    @TempDir Path workspace;

    @Test
    void keepsEventAndStateContractWithUnsafeHostToolsDisabled() {
        Model model = new Model() {
            @Override
            public Flux<ChatResponse> stream(List<io.agentscope.core.message.Msg> messages,
                                             List<io.agentscope.core.model.ToolSchema> tools,
                                             io.agentscope.core.model.GenerateOptions options) {
                return Flux.just(ChatResponse.builder()
                        .content(List.of(TextBlock.builder().text("done").build()))
                        .finishReason("stop")
                        .build());
            }

            @Override
            public String getModelName() {
                return "test-model";
            }
        };
        InMemoryAgentStateStore store = new InMemoryAgentStateStore();
        RuntimeContext context = RuntimeContext.builder().userId("42").sessionId("conversation-1").build();
        AtomicReference<List<Msg>> nextModelInput = new AtomicReference<>();

        try (HarnessAgent agent = newAgent(model, store)) {
            assertTrue(agent.streamEvents(new UserMessage("hello"), context)
                    .collectList().block().stream().anyMatch(AgentResultEvent.class::isInstance));
            assertTrue(store.exists("42", "conversation-1"));
            assertTrue(store.get("42", "conversation-1", "agent_state", AgentState.class).isPresent());
            assertTrue(agent.getCompactionHook() != null);
        }

        Model observingModel = new Model() {
            @Override
            public Flux<ChatResponse> stream(List<Msg> messages,
                                             List<io.agentscope.core.model.ToolSchema> tools,
                                             io.agentscope.core.model.GenerateOptions options) {
                nextModelInput.set(List.copyOf(messages));
                return model.stream(messages, tools, options);
            }

            @Override
            public String getModelName() {
                return "test-model";
            }
        };
        try (HarnessAgent restored = newAgent(observingModel, store)) {
            restored.streamEvents(new UserMessage("follow-up"), context).collectList().block();
        }
        assertTrue(nextModelInput.get().stream().anyMatch(msg ->
                msg instanceof UserMessage && msg.getTextContent().contains("hello")));
        assertTrue(nextModelInput.get().stream().anyMatch(msg ->
                msg instanceof UserMessage && msg.getTextContent().contains("follow-up")));
    }

    private HarnessAgent newAgent(Model model, InMemoryAgentStateStore store) {
        return HarnessAgent.builder().name("test").model(model)
                .workspace(workspace).stateStore(store)
                .disableShellTool().disableFilesystemTools().disableWebTools()
                .disableMemoryTools().disableMemoryHooks().disableWorkspaceContext()
                .disableDefaultWorkspaceSkills().disableSubagents().disableToolsConfig()
                .disableTranscript()
                .enableTaskList().build();
    }
}
