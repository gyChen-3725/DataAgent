package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.ChatStreamEvent;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgentScopeTurnPersistenceTest {

    @Test
    void recordsCompleteBeforeSendingItToTheClient() {
        ChatStreamEvent text = ChatStreamEvent.text("Text", "answer", null);
        ChatStreamEvent complete = ChatStreamEvent.complete(0, 0, "conversation", 7L, null);
        List<ChatStreamEvent> stored = new ArrayList<>();
        List<ChatStreamEvent> sent = new ArrayList<>();

        AgentScopeChatRuntime.persistBeforeTerminal(Flux.just(text, complete),
                        new ArrayList<>(), (timeline, status) -> {
                            assertEquals("COMPLETED", status);
                            assertEquals(List.of(text), sent);
                            stored.addAll(timeline);
                        })
                .doOnNext(sent::add)
                .blockLast();

        assertEquals(List.of(text, complete), stored);
        assertEquals(stored, sent);
    }

    @Test
    void doesNotSendCompleteWhenRecordingFails() {
        ChatStreamEvent text = ChatStreamEvent.text("Text", "answer", null);
        ChatStreamEvent complete = ChatStreamEvent.complete(0, 0, "conversation", 7L, null);
        List<ChatStreamEvent> sent = new ArrayList<>();

        assertThrows(IllegalStateException.class, () ->
                AgentScopeChatRuntime.persistBeforeTerminal(Flux.just(text, complete),
                                new ArrayList<>(), (timeline, status) -> {
                                    throw new IllegalStateException("database unavailable");
                                })
                        .doOnNext(sent::add)
                        .blockLast());

        assertEquals(List.of(text), sent);
    }
}
