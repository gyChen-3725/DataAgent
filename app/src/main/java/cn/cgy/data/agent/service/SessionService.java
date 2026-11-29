package cn.cgy.data.agent.service;

import cn.cgy.data.agent.auth.service.AuthService;
import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import cn.cgy.data.agent.domain.entities.DataAgentConversation;
import cn.cgy.data.agent.domain.entities.DataAgentFile;
import cn.cgy.data.agent.domain.entities.DataAgentSession;
import cn.cgy.data.agent.domain.vo.ConversationDetailVO;
import cn.cgy.data.agent.domain.vo.ConversationPage;
import cn.cgy.data.agent.domain.vo.ConversationVO;
import cn.cgy.data.agent.domain.vo.SessionMessageVO;
import cn.cgy.data.agent.mapper.DataAgentConversationMapper;
import cn.cgy.data.agent.mapper.DataAgentSessionMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 会话管理服务。
 *
 * <p>v1.0.1：data_agent_conversation 记录每次调用边界，data_agent_session 按 state_key 存储消息链。
 * 会话列表从 data_agent_conversation 聚合，时间线从 original_messages 重构。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SessionService {

    private static final int TITLE_MAX_LENGTH = 40;
    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final ObjectMapper objectMapper = new ObjectMapper();

    private final DataAgentConversationMapper conversationMapper;
    private final DataAgentSessionMapper sessionMapper;
    private final FileManageService fileManageService;
    private final AuthService authService;
    private final LiveStreamRegistry liveStreams;
    private final AgentScopeChatRuntime agentScopeRuntime;

    /**
     * 列出会话（按最近活跃倒序，按 conversationId 聚合，分页返回）。
     */
    public ConversationPage listConversations(Integer page, Integer size) {
        int p = page == null || page < 0 ? 0 : page;
        int s = size == null || size <= 0 ? DEFAULT_PAGE_SIZE : size;

        String currentUserId = currentUserIdOrNull();
        if (currentUserId == null) {
            return ConversationPage.empty(p, s);
        }

        List<DataAgentConversation> all = conversationMapper.selectList(
                new LambdaQueryWrapper<DataAgentConversation>()
                        .eq(DataAgentConversation::getUserId, currentUserId)
                        .orderByDesc(DataAgentConversation::getCreatedAt)
        );
        if (all.isEmpty()) {
            return ConversationPage.empty(p, s);
        }

        // groupingBy 保持插入顺序 = 最近活跃的会话排前面
        Map<String, List<DataAgentConversation>> grouped = all.stream()
                .collect(Collectors.groupingBy(
                        DataAgentConversation::getConversationId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        // 进行中的流一次取全，避免列表逐会话查询（redis 模式下是逐次网络往返）
        Set<String> activeIds = liveStreams.activeConversationIds();

        List<ConversationVO> allConvs = grouped.entrySet().stream().map(e -> {
            List<DataAgentConversation> rounds = e.getValue();
            DataAgentConversation latest = rounds.get(0);
            DataAgentConversation first = rounds.get(rounds.size() - 1);
            return new ConversationVO(
                    e.getKey(),
                    truncate(first.getQuestion()),
                    rounds.size(),
                    first.getCreatedAt(),
                    latest.getCreatedAt(),
                    activeIds.contains(e.getKey())
            );
        }).toList();

        int total = allConvs.size();
        int from = Math.min(p * s, total);
        int to = Math.min(from + s, total);
        boolean hasMore = to < total;
        return new ConversationPage(allConvs.subList(from, to), total, p, s, hasMore);
    }

    /**
     * 查询会话详情（包含所有问答轮次，按时间正序）。
     */
    public ConversationDetailVO getConversation(String conversationId) {
        String currentUserId = currentUserIdOrNull();
        if (currentUserId == null) {
            return null;
        }

        List<DataAgentConversation> sessions = conversationMapper.selectList(
                new LambdaQueryWrapper<DataAgentConversation>()
                        .eq(DataAgentConversation::getConversationId, conversationId)
                        .eq(DataAgentConversation::getUserId, currentUserId)
                        .orderByAsc(DataAgentConversation::getCreatedAt)
        );
        if (sessions.isEmpty()) {
            return null;
        }

        List<SessionMessageVO> messages = sessions.stream()
                .map(this::buildSessionMessage)
                .toList();

        return new ConversationDetailVO(conversationId, messages);
    }

    private SessionMessageVO buildSessionMessage(DataAgentConversation conv) {
        Long sessionId = conv.getSessionId() != null ? Long.parseLong(conv.getSessionId()) : null;
        List<SessionMessageVO.AttachmentInfo> attachments = loadAttachments(sessionId);
        String agentScopeTimeline = loadAgentScopeTimeline(conv.getConversationId(), conv.getSessionId());
        if (agentScopeTimeline != null) {
            try {
                List<ChatStreamEvent> events = objectMapper.readValue(agentScopeTimeline,
                        new com.fasterxml.jackson.core.type.TypeReference<>() { });
                String answer = events.stream()
                        .filter(event -> "Text".equals(event.type()))
                        .map(ChatStreamEvent::content)
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.joining());
                List<Map<String, Object>> timeline = buildAgentScopeTimeline(events);
                return new SessionMessageVO(sessionId, conv.getQuestion(), answer,
                        objectMapper.writeValueAsString(timeline), conv.getCreatedAt(), attachments);
            } catch (Exception e) {
                log.warn("Invalid AgentScope timeline: conversationId={} turn={}",
                        conv.getConversationId(), conv.getSessionId(), e);
            }
        }
        List<Message> originalMessages = loadOriginalMessages(conv.getConversationId(), conv.getSessionId());
        String answer = extractAnswer(originalMessages);
        String timeline = buildTimeline(originalMessages);
        return new SessionMessageVO(sessionId, conv.getQuestion(), answer, timeline,
                conv.getCreatedAt(), attachments);
    }

    /** Rebuild the same grouped cards that the live browser stream displays. */
    static List<Map<String, Object>> buildAgentScopeTimeline(List<ChatStreamEvent> events) {
        List<Map<String, Object>> timeline = new ArrayList<>();
        for (ChatStreamEvent event : events) {
            if ("Text".equals(event.type()) || "Thinking".equals(event.type())) {
                String content = event.content();
                if (content == null || content.isEmpty()) continue;
                String type = "Text".equals(event.type()) ? "text" : "thinking";
                Map<String, Object> last = timeline.isEmpty() ? null : timeline.get(timeline.size() - 1);
                if (last != null && type.equals(last.get("type"))) {
                    last.put("content", last.get("content") + content);
                } else {
                    Map<String, Object> text = new LinkedHashMap<>();
                    text.put("type", type);
                    text.put("content", content);
                    timeline.add(text);
                }
            } else if ("ToolStart".equals(event.type())) {
                if ("TodoWrite".equalsIgnoreCase(event.toolName())) {
                    List<Map<String, Object>> items = parseTodoItems(event.arguments());
                    if (!items.isEmpty()) timeline.add(Map.of("type", "todo", "items", items));
                    continue;
                }
                Map<String, Object> tool = new LinkedHashMap<>();
                tool.put("type", "tool");
                tool.put("toolName", event.toolName());
                tool.put("toolCallId", event.toolCallId());
                tool.put("arguments", event.arguments());
                tool.put("status", "pending");
                timeline.add(tool);
            } else if ("ToolEnd".equals(event.type())) {
                for (int i = timeline.size() - 1; i >= 0; i--) {
                    Map<String, Object> item = timeline.get(i);
                    if ("tool".equals(item.get("type"))
                            && java.util.Objects.equals(event.toolCallId(), item.get("toolCallId"))) {
                        item.put("status", "completed");
                        item.put("result", event.result());
                        break;
                    }
                }
            }
        }
        return timeline;
    }

    private String loadAgentScopeTimeline(String conversationId, String sessionId) {
        DataAgentSession row = sessionMapper.selectOne(new LambdaQueryWrapper<DataAgentSession>()
                .eq(DataAgentSession::getConversationId, conversationId)
                .eq(DataAgentSession::getSessionId, sessionId)
                .eq(DataAgentSession::getStateKey, "chat_timeline")
                .last("LIMIT 1"));
        return row == null ? null : row.getStateData();
    }

    /**
     * 加载指定会话的 original_messages。
     */
    private List<Message> loadOriginalMessages(String conversationId, String sessionId) {
        List<DataAgentSession> rows = sessionMapper.selectList(
                new LambdaQueryWrapper<DataAgentSession>()
                        .eq(DataAgentSession::getConversationId, conversationId)
                        .eq(DataAgentSession::getSessionId, sessionId)
                        .eq(DataAgentSession::getStateKey, "original_messages")
                        .orderByAsc(DataAgentSession::getItemIndex)
        );
        List<Message> all = new ArrayList<>();
        for (DataAgentSession row : rows) {
            if (row.getStateData() != null && !row.getStateData().isBlank()) {
                all.addAll(LegacyMessageReader.fromJson(row.getStateData()));
            }
        }
        return all;
    }

    /**
     * 从消息链中提取最终回答：跳过末尾的收尾性短文本（如「任务已完成」），取第一个实质性报告。
     */
    private String extractAnswer(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return "";
        }
        String lastNonBlank = "";
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message msg = messages.get(i);
            if (msg instanceof AssistantMessage am) {
                String text = am.getText();
                if (text != null && !text.isBlank()) {
                    if (lastNonBlank.isEmpty()) {
                        lastNonBlank = text;
                    }
                    if (isSubstantial(text)) {
                        return text;
                    }
                }
            }
        }
        return lastNonBlank;
    }

    /**
     * 实质性报告判定：够长，或带 markdown 结构（标题/表格/链接）。
     */
    private static boolean isSubstantial(String text) {
        if (text.length() >= 100) {
            return true;
        }
        return text.contains("#") || text.contains("|") || text.contains("http");
    }

    /**
     * 从消息链重构前端时间线 JSON。
     * AssistantMessage 拆为三阶段：思考(reasoning_content) → 正文(content) → 工具调用。
     */
    private String buildTimeline(List<Message> messages) {
        if (messages == null || messages.isEmpty()) {
            return "[]";
        }
        List<Map<String, Object>> events = new ArrayList<>();
        Set<String> seenToolCallIds = new LinkedHashSet<>();

        for (Message msg : messages) {
            if (msg instanceof AssistantMessage am) {
                // 1. 思考过程 (reasoning_content)
                String reasoning = extractReasoning(am);
                if (reasoning != null && !reasoning.isBlank()) {
                    events.add(Map.of("type", "thinking", "content", reasoning));
                }
                // 2. 正文回答
                String text = am.getText();
                if (text != null && !text.isBlank()) {
                    events.add(Map.of("type", "text", "content", text));
                }
                // 3. 工具调用（TodoWrite → todo 执行计划面板，其余 → 普通 tool 卡片）
                List<AssistantMessage.ToolCall> toolCalls = am.getToolCalls();
                if (toolCalls != null) {
                    for (AssistantMessage.ToolCall tc : toolCalls) {
                        if ("TodoWrite".equalsIgnoreCase(tc.name())) {
                            List<Map<String, Object>> items = parseTodoItems(tc.arguments());
                            if (!items.isEmpty()) {
                                events.add(Map.of("type", "todo", "items", (Object) items));
                            }
                            continue;
                        }
                        seenToolCallIds.add(tc.id());
                        Map<String, Object> toolEvent = new LinkedHashMap<>();
                        toolEvent.put("type", "tool");
                        toolEvent.put("toolName", tc.name());
                        toolEvent.put("toolCallId", tc.id());
                        toolEvent.put("arguments", tc.arguments());
                        toolEvent.put("status", "pending");
                        events.add(toolEvent);
                    }
                }
            } else if (msg instanceof ToolResponseMessage trm) {
                for (ToolResponseMessage.ToolResponse tr : trm.getResponses()) {
                    if (seenToolCallIds.contains(tr.id())) {
                        for (int i = events.size() - 1; i >= 0; i--) {
                            Map<String, Object> event = events.get(i);
                            if ("tool".equals(event.get("type"))
                                    && tr.id().equals(event.get("toolCallId"))
                                    && "pending".equals(event.get("status"))) {
                                event.put("result", tr.responseData());
                                event.put("status", "completed");
                                break;
                            }
                        }
                    }
                }
            }
        }

        try {
            return objectMapper.writeValueAsString(events);
        } catch (Exception e) {
            log.warn("Failed to serialize timeline: {}", e.getMessage());
            return "[]";
        }
    }

    /**
     * 将 TodoWrite 参数中的 todos 转为前端 todo 面板所需的 items 格式。
     * 参数格式：{"todos": [{"content": "...", "status": "pending", "activeForm": "..."}]}
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> parseTodoItems(String arguments) {
        try {
            Map<String, Object> args = objectMapper.readValue(arguments, Map.class);
            List<Map<String, Object>> todos = (List<Map<String, Object>>) args.get("todos");
            if (todos == null) return List.of();
            List<Map<String, Object>> items = new ArrayList<>();
            for (Map<String, Object> todo : todos) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("text", todo.getOrDefault("content", ""));
                item.put("status", todo.getOrDefault("status", "pending"));
                items.add(item);
            }
            return items;
        } catch (Exception e) {
            log.warn("Failed to parse TodoWrite arguments: {}", e.getMessage());
            return List.of();
        }
    }

    /**
     * 从 AssistantMessage metadata 提取 reasoning_content（兼容两种 key）。
     */
    private String extractReasoning(AssistantMessage am) {
        Map<String, Object> metadata = am.getMetadata();
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        Object rc = metadata.get("reasoningContent");
        if (rc == null) {
            rc = metadata.get("reasoning_content");
        }
        return rc instanceof String s ? s : null;
    }

    /**
     * 删除会话（仅当前用户自己的）。
     */
    public boolean deleteConversation(String conversationId) {
        String currentUserId = currentUserIdOrNull();
        if (currentUserId == null) {
            return false;
        }
        int deleted = conversationMapper.delete(
                new LambdaQueryWrapper<DataAgentConversation>()
                        .eq(DataAgentConversation::getConversationId, conversationId)
                        .eq(DataAgentConversation::getUserId, currentUserId)
        );
        sessionMapper.delete(
                new LambdaQueryWrapper<DataAgentSession>()
                        .eq(DataAgentSession::getConversationId, conversationId)
        );
        if (deleted > 0) {
            agentScopeRuntime.deleteConversationState(currentUserId, conversationId);
        }
        log.info("[session] 删除会话: userId={}, conversationId={}, 调用数={}",
                currentUserId, conversationId, deleted);
        return deleted > 0;
    }

    /**
     * 按 data_agent_conversation 主键 id 反查该轮上传的文件元数据。
     */
    private List<SessionMessageVO.AttachmentInfo> loadAttachments(Long convId) {
        if (convId == null) {
            return List.of();
        }
        List<DataAgentFile> files = fileManageService.listBySessionId(convId);
        if (files == null || files.isEmpty()) {
            return List.of();
        }
        return files.stream()
                .map(f -> new SessionMessageVO.AttachmentInfo(
                        f.getFileId(), f.getFileName(), f.getFileType(), f.getFileSize()))
                .toList();
    }

    private String currentUserIdOrNull() {
        Long uid = authService.getCurrentUserIdOrNull();
        return uid == null ? null : uid.toString();
    }

    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > TITLE_MAX_LENGTH
                ? text.substring(0, TITLE_MAX_LENGTH) + "..."
                : text;
    }
}
