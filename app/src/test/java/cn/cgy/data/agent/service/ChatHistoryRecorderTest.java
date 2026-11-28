package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import cn.cgy.data.agent.domain.entities.DataAgentConversation;
import cn.cgy.data.agent.domain.entities.DataAgentSession;
import cn.cgy.data.agent.mapper.DataAgentConversationMapper;
import cn.cgy.data.agent.mapper.DataAgentSessionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class ChatHistoryRecorderTest {

    @Test
    void rejectsConversationIdAlreadyOwnedByAnotherUser() {
        DataAgentConversationMapper conversations = mock(DataAgentConversationMapper.class);
        ChatHistoryRecorder recorder = new ChatHistoryRecorder(conversations,
                mock(DataAgentSessionMapper.class), new ObjectMapper());
        when(conversations.selectCount(any())).thenReturn(1L);

        assertThrows(SecurityException.class,
                () -> recorder.assertConversationAvailableForUser("conversation-1", "7"));
    }

    @Test
    void storesTurnAndReplayableTimelineInExistingTables() throws Exception {
        DataAgentConversationMapper conversations = mock(DataAgentConversationMapper.class);
        DataAgentSessionMapper sessions = mock(DataAgentSessionMapper.class);
        ObjectMapper mapper = new ObjectMapper();
        ChatHistoryRecorder recorder = new ChatHistoryRecorder(conversations, sessions, mapper);

        recorder.record(42L, "conversation-1", "7", "你好",
                List.of(ChatStreamEvent.text("Text", "回答", "agent"),
                        ChatStreamEvent.complete(3, 4, "conversation-1", 42L, "agent")),
                "COMPLETED");

        ArgumentCaptor<DataAgentConversation> conversation = ArgumentCaptor.forClass(DataAgentConversation.class);
        ArgumentCaptor<DataAgentSession> timeline = ArgumentCaptor.forClass(DataAgentSession.class);
        verify(conversations).insert(conversation.capture());
        verify(sessions).insert(timeline.capture());
        assertEquals(42L, conversation.getValue().getId());
        assertEquals("7", conversation.getValue().getUserId());
        assertEquals("COMPLETED", conversation.getValue().getStatus());
        assertEquals("chat_timeline", timeline.getValue().getStateKey());
        assertEquals("42", timeline.getValue().getSessionId());
        assertEquals("回答", mapper.readTree(timeline.getValue().getStateData()).get(0).get("content").asText());
    }

    @Test
    void loadsOnlyLegacyTurnsInChronologicalOrder() {
        DataAgentConversationMapper conversations = mock(DataAgentConversationMapper.class);
        DataAgentSessionMapper sessions = mock(DataAgentSessionMapper.class);
        ChatHistoryRecorder recorder = new ChatHistoryRecorder(conversations, sessions, new ObjectMapper());

        DataAgentConversation newer = new DataAgentConversation();
        newer.setConversationId("conversation-1");
        newer.setSessionId("2");
        newer.setUserId("7");
        newer.setQuestion("第二问");
        DataAgentConversation older = new DataAgentConversation();
        older.setConversationId("conversation-1");
        older.setSessionId("1");
        older.setUserId("7");
        older.setQuestion("第一问");
        when(conversations.selectList(any())).thenReturn(List.of(newer, older));

        DataAgentSession latest = new DataAgentSession();
        latest.setStateData("[{\"role\":\"assistant\",\"content\":\"第二答\"}]");
        DataAgentSession first = new DataAgentSession();
        first.setStateData("[{\"role\":\"assistant\",\"content\":\"第一答\"}]");
        when(sessions.selectList(any())).thenReturn(List.of(latest), List.of(first));

        assertEquals(List.of(new ChatHistoryRecorder.LegacyTurn("第一问", "第一答"),
                        new ChatHistoryRecorder.LegacyTurn("第二问", "第二答")),
                recorder.legacyTurns("conversation-1", "7"));
    }

    @Test
    void boundsImportedHistorySize() {
        DataAgentConversationMapper conversations = mock(DataAgentConversationMapper.class);
        DataAgentSessionMapper sessions = mock(DataAgentSessionMapper.class);
        ChatHistoryRecorder recorder = new ChatHistoryRecorder(conversations, sessions, new ObjectMapper());
        List<DataAgentConversation> recent = new java.util.ArrayList<>();
        for (int i = 0; i < 5; i++) {
            DataAgentConversation turn = new DataAgentConversation();
            turn.setSessionId(Integer.toString(i));
            turn.setQuestion("问".repeat(900));
            recent.add(turn);
        }
        when(conversations.selectList(any())).thenReturn(recent);
        DataAgentSession row = new DataAgentSession();
        row.setStateData("[{\"role\":\"assistant\",\"content\":\"" + "答".repeat(1700) + "\"}]");
        when(sessions.selectList(any())).thenReturn(List.of(row));

        List<ChatHistoryRecorder.LegacyTurn> imported = recorder.legacyTurns("conversation-1", "7");
        assertEquals(4, imported.size());
        assertEquals(800, imported.getFirst().question().length());
        assertEquals(1600, imported.getFirst().answer().length());
    }
}
