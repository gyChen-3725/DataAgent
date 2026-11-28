package cn.cgy.data.agent.service;

import cn.cgy.data.agent.auth.service.AuthService;
import cn.cgy.data.agent.controller.AgentController;
import cn.cgy.data.agent.domain.dto.ChatRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentControllerAccessTest {

    @Test
    void rejectsForeignConversationBeforeStartingAnAgent() {
        AgentScopeChatRuntime runtime = mock(AgentScopeChatRuntime.class);
        ChatHistoryRecorder history = mock(ChatHistoryRecorder.class);
        AuthService auth = mock(AuthService.class);
        LiveStreamRegistry streams = mock(LiveStreamRegistry.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<ConversationCoordinator> coordinators = mock(ObjectProvider.class);
        AgentController controller = new AgentController(runtime, history, auth, streams, coordinators);
        when(auth.getCurrentUserIdOrNull()).thenReturn(7L);
        doThrow(new SecurityException("foreign conversation"))
                .when(history).assertConversationAvailableForUser("conversation-1", "7");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.stream(new ChatRequest("hello", "conversation-1",
                        false, null, false, null)));

        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(runtime);
    }
}
