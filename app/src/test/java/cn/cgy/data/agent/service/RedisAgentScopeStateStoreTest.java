package cn.cgy.data.agent.service;

import io.agentscope.core.message.UserMessage;
import io.agentscope.core.message.Msg;
import io.agentscope.core.state.AgentState;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedisAgentScopeStateStoreTest {

    @Test
    @SuppressWarnings("unchecked")
    void roundTripsStateAndIsolatesUsers() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        HashOperations<String, Object, Object> hashOps = mock(HashOperations.class);
        SetOperations<String, String> setOps = mock(SetOperations.class);
        when(redis.opsForHash()).thenReturn(hashOps);
        when(redis.opsForSet()).thenReturn(setOps);
        Map<String, Map<String, String>> hashes = new HashMap<>();
        Map<String, Set<String>> indexes = new HashMap<>();
        doAnswer(call -> {
            String key = call.getArgument(0);
            hashes.computeIfAbsent(key, ignored -> new HashMap<>())
                    .put(call.getArgument(1), call.getArgument(2));
            return null;
        }).when(hashOps).put(anyString(), anyString(), anyString());
        when(hashOps.get(anyString(), anyString())).thenAnswer(call ->
                hashes.getOrDefault(call.getArgument(0), Map.of()).get(call.getArgument(1)));
        when(redis.hasKey(anyString())).thenAnswer(call ->
                hashes.containsKey(call.getArgument(0)));
        when(redis.delete(anyString())).thenAnswer(call ->
                hashes.remove(call.getArgument(0)) != null);
        when(setOps.add(anyString(), anyString())).thenAnswer(call -> {
            indexes.computeIfAbsent(call.getArgument(0), ignored -> new HashSet<>())
                    .add(call.getArgument(1));
            return 1L;
        });
        when(setOps.members(anyString())).thenAnswer(call ->
                indexes.getOrDefault(call.getArgument(0), Set.of()));
        when(setOps.remove(anyString(), anyString())).thenAnswer(call -> {
            indexes.getOrDefault(call.getArgument(0), Set.of()).remove(call.getArgument(1));
            return 1L;
        });

        RedisAgentScopeStateStore store = new RedisAgentScopeStateStore(redis);
        AgentState state = AgentState.builder().userId("7").sessionId("conversation-1")
                .context(List.of(new UserMessage("你好"))).build();
        store.save("7", "conversation-1", "agent_state", state);

        assertTrue(store.exists("7", "conversation-1"));
        assertFalse(store.exists("8", "conversation-1"));
        assertEquals("你好", store.get("7", "conversation-1", "agent_state", AgentState.class)
                .orElseThrow().getContext().getFirst().getTextContent());
        store.save("7", "conversation-1", "messages", List.of(new UserMessage("列表消息")));
        assertEquals("列表消息", store.getList("7", "conversation-1", "messages", Msg.class)
                .getFirst().getTextContent());
        assertEquals(Set.of("conversation-1"), store.listSessionIds("7"));
        store.delete("7", "conversation-1");
        assertFalse(store.exists("7", "conversation-1"));
        assertEquals(Set.of(), store.listSessionIds("7"));
    }
}
