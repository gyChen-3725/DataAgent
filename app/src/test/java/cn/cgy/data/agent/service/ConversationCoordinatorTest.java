package cn.cgy.data.agent.service;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConversationCoordinatorTest {

    @Test
    void passesAuthenticatedUserThroughInterruptBroadcast() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        AgentScopeChatRuntime runtime = mock(AgentScopeChatRuntime.class);
        ConversationCoordinator coordinator = new ConversationCoordinator(redis, runtime);

        coordinator.broadcastInterrupt("conversation-1", "42");
        verify(redis).convertAndSend("dodo:conv:interrupt", "42\nconversation-1");

        Message message = mock(Message.class);
        when(message.getBody()).thenReturn("42\nconversation-1".getBytes(StandardCharsets.UTF_8));
        coordinator.onMessage(message, null);
        verify(runtime).interrupt("conversation-1", "42");
    }

    @Test
    void ignoresOldBroadcastWithoutUserIdentity() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        AgentScopeChatRuntime runtime = mock(AgentScopeChatRuntime.class);
        ConversationCoordinator coordinator = new ConversationCoordinator(redis, runtime);
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn("conversation-1".getBytes(StandardCharsets.UTF_8));

        coordinator.onMessage(message, null);

        verifyNoInteractions(runtime);
    }
}
