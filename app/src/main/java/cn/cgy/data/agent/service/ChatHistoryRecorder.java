package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import cn.cgy.data.agent.domain.entities.DataAgentConversation;
import cn.cgy.data.agent.domain.entities.DataAgentSession;
import cn.cgy.data.agent.mapper.DataAgentConversationMapper;
import cn.cgy.data.agent.mapper.DataAgentSessionMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Projects AgentScope turns into the existing conversation list and timeline tables. */
@Service
@RequiredArgsConstructor
public class ChatHistoryRecorder {

    private final DataAgentConversationMapper conversations;
    private final DataAgentSessionMapper sessions;
    private final ObjectMapper mapper;

    public record LegacyTurn(String question, String answer) { }

    public void assertConversationAvailableForUser(String conversationId, String userId) {
        Long foreignTurns = conversations.selectCount(new LambdaQueryWrapper<DataAgentConversation>()
                .eq(DataAgentConversation::getConversationId, conversationId)
                .ne(DataAgentConversation::getUserId, userId));
        if (foreignTurns != null && foreignTurns > 0) {
            throw new SecurityException("Conversation belongs to another user");
        }
    }

    /** Load a few old turns only for the authenticated owner of this conversation. */
    public List<LegacyTurn> legacyTurns(String conversationId, String userId) {
        List<DataAgentConversation> recent = conversations.selectList(
                new LambdaQueryWrapper<DataAgentConversation>()
                        .eq(DataAgentConversation::getConversationId, conversationId)
                        .eq(DataAgentConversation::getUserId, userId)
                        .orderByDesc(DataAgentConversation::getCreatedAt)
                        .last("LIMIT 12"));
        if (recent == null || recent.isEmpty()) return List.of();

        List<LegacyTurn> turns = new ArrayList<>();
        for (DataAgentConversation turn : recent) {
            List<DataAgentSession> rows = sessions.selectList(new LambdaQueryWrapper<DataAgentSession>()
                    .eq(DataAgentSession::getConversationId, conversationId)
                    .eq(DataAgentSession::getSessionId, turn.getSessionId())
                    .eq(DataAgentSession::getStateKey, "original_messages")
                    .orderByAsc(DataAgentSession::getItemIndex));
            if (rows == null || rows.isEmpty()) continue;
            String answer = latestAnswer(rows);
            if (answer.isBlank()) continue;
            turns.add(new LegacyTurn(clip(turn.getQuestion(), 800), clip(answer, 1600)));
            if (turns.size() == 4) break;
        }
        Collections.reverse(turns);
        return List.copyOf(turns);
    }

    private static String latestAnswer(List<DataAgentSession> rows) {
        String answer = "";
        for (DataAgentSession row : rows) {
            if (row.getStateData() == null || row.getStateData().isBlank()) continue;
            for (Message message : LegacyMessageReader.fromJson(row.getStateData())) {
                if (message instanceof AssistantMessage assistant
                        && assistant.getText() != null && !assistant.getText().isBlank()) {
                    answer = assistant.getText();
                }
            }
        }
        return answer;
    }

    private static String clip(String value, int maxLength) {
        if (value == null) return "";
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    @Transactional
    public void record(long turnId, String conversationId, String userId, String question,
                       List<ChatStreamEvent> events, String status) {
        LocalDateTime now = LocalDateTime.now();
        DataAgentConversation conversation = new DataAgentConversation();
        conversation.setId(turnId);
        conversation.setConversationId(conversationId);
        conversation.setSessionId(Long.toString(turnId));
        conversation.setUserId(userId);
        conversation.setQuestion(question);
        conversation.setStatus(status);
        conversation.setCreatedAt(now);
        conversation.setCompletedAt(now);
        conversations.insert(conversation);

        DataAgentSession history = new DataAgentSession();
        history.setConversationId(conversationId);
        history.setSessionId(Long.toString(turnId));
        history.setStateKey("chat_timeline");
        history.setItemIndex(0);
        history.setCreatedAt(now);
        history.setUpdatedAt(now);
        try {
            history.setStateData(mapper.writeValueAsString(events));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Unable to store chat timeline", e);
        }
        sessions.insert(history);
    }
}
