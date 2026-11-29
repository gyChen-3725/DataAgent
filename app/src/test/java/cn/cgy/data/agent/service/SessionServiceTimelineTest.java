package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SessionServiceTimelineTest {

    @Test
    void groupsStreamFragmentsIntoTheSameCardsAsLiveChat() {
        List<Map<String, Object>> timeline = SessionService.buildAgentScopeTimeline(List.of(
                ChatStreamEvent.text("Thinking", "用户说", null),
                ChatStreamEvent.text("Thinking", "ok", null),
                ChatStreamEvent.text("Text", "好的", null),
                ChatStreamEvent.text("Text", "，随时召唤我。", null),
                ChatStreamEvent.complete(0, 0, "conv", 1L, null)
        ));

        assertEquals(List.of(
                Map.of("type", "thinking", "content", "用户说ok"),
                Map.of("type", "text", "content", "好的，随时召唤我。")
        ), timeline);
    }

    @Test
    void keepsToolBoundaryBetweenTextSegments() {
        List<Map<String, Object>> timeline = SessionService.buildAgentScopeTimeline(List.of(
                ChatStreamEvent.text("Text", "查询前", null),
                ChatStreamEvent.tool("ToolStart", "listTables", "call-1", "{}", null),
                ChatStreamEvent.tool("ToolEnd", "listTables", "call-1", "完成", null),
                ChatStreamEvent.text("Text", "查询后", null)
        ));

        assertEquals(3, timeline.size());
        assertEquals("查询前", timeline.get(0).get("content"));
        assertEquals("tool", timeline.get(1).get("type"));
        assertEquals("completed", timeline.get(1).get("status"));
        assertEquals("完成", timeline.get(1).get("result"));
        assertEquals("查询后", timeline.get(2).get("content"));
    }
}
