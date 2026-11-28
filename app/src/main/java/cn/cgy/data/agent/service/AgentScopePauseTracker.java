package cn.cgy.data.agent.service;

import io.agentscope.core.message.GenerateReason;
import io.agentscope.core.message.Msg;
import io.agentscope.core.state.AgentState;
import io.agentscope.core.state.AgentStateStore;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Reads persisted AgentScope interruption state after a process restart. */
final class AgentScopePauseTracker {

    private static final String STATE_KEY = "agent_state";

    private final AgentStateStore stateStore;
    private final Map<String, String> requested = new ConcurrentHashMap<>();

    AgentScopePauseTracker(AgentStateStore stateStore) {
        this.stateStore = stateStore;
    }

    void interruptRequested(String conversationId, String userId) {
        requested.put(conversationId, userId);
    }

    boolean hasInterruptedState(String conversationId, String userId) {
        if (userId == null || userId.isBlank()) return false;
        if (userId.equals(requested.get(conversationId))) return true;
        return pausedState(conversationId, userId) != null;
    }

    void completed(String conversationId, String userId, boolean paused, boolean failed) {
        if (paused) {
            requested.put(conversationId, userId);
        } else if (!failed) {
            requested.remove(conversationId, userId);
        }
    }

    void discard(String conversationId, String userId) {
        requested.remove(conversationId, userId);
        AgentState state = pausedState(conversationId, userId);
        if (state == null) return;
        List<Msg> context = state.contextMutable();
        context.remove(context.size() - 1);
        stateStore.save(userId, conversationId, STATE_KEY, state);
    }

    void delete(String conversationId, String userId) {
        requested.remove(conversationId, userId);
        stateStore.delete(userId, conversationId);
    }

    private AgentState pausedState(String conversationId, String userId) {
        if (userId == null || userId.isBlank()) return null;
        AgentState state = stateStore.get(userId, conversationId, STATE_KEY, AgentState.class)
                .orElse(null);
        if (state == null || state.getContext().isEmpty()) return null;
        Msg last = state.getContext().getLast();
        GenerateReason reason = last.getGenerateReason();
        return reason == GenerateReason.INTERRUPTED
                || reason == GenerateReason.TOOL_SUSPENDED
                || reason == GenerateReason.PERMISSION_ASKING ? state : null;
    }
}
