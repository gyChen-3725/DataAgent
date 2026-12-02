package cn.cgy.data.agent.sql.business;

import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Process-local snapshots of selected, masked business query results. */
@Component
public final class BusinessResultStore {
    private static final int CAPACITY = 128;
    private static final Duration RETENTION = Duration.ofMinutes(20);
    private final Clock clock;
    private final Map<String, Snapshot> snapshots = new LinkedHashMap<>();

    public BusinessResultStore() { this(Clock.systemUTC()); }

    BusinessResultStore(Clock clock) { this.clock = clock; }

    synchronized Reference store(String conversationId, String runId, String catalogRevision,
                                 BusinessQueryExecutor.Execution execution, Metadata metadata) {
        var data = execution.result();
        if (execution.access() == null || data == null || !data.success() || data.columns().isEmpty()
                || data.columns().stream().map(c -> c.toLowerCase(Locale.ROOT)).distinct().count() != data.columns().size()) {
            return null;
        }
        long now = clock.millis();
        snapshots.values().removeIf(snapshot -> snapshot.reference().expiresAtMillis() <= now);
        if (snapshots.size() >= CAPACITY) snapshots.remove(snapshots.keySet().iterator().next());
        var ref = new Reference(UUID.randomUUID().toString(), runId, catalogRevision, List.copyOf(data.columns()),
                data.rowCount(), !data.truncated(), metadata, now + RETENTION.toMillis());
        snapshots.put(ref.id(), new Snapshot(ref, conversationId, execution.access(), data.rows().stream()
                .map(row -> Collections.unmodifiableMap(new LinkedHashMap<>(row))).toList()));
        return ref;
    }

    synchronized Snapshot find(String resultId, String conversationId, String userId) {
        Snapshot snapshot = snapshots.get(resultId);
        if (snapshot == null || !snapshot.conversationId().equals(conversationId)
                || !snapshot.access().userId().toString().equals(userId)) return null;
        if (snapshot.reference().expiresAtMillis() <= clock.millis()) {
            snapshots.remove(resultId);
            return null;
        }
        return snapshot;
    }

    synchronized void invalidate(Snapshot snapshot) {
        snapshots.remove(snapshot.reference().id(), snapshot);
    }

    public record Metadata(String metric, String grain, String unit, String definition) { }

    public record Reference(String id, String runId, String catalogRevision, List<String> columns,
                            int rowCount, boolean complete, Metadata metadata, long expiresAtMillis) { }

    record Snapshot(Reference reference, String conversationId, BusinessQueryExecutor.Access access,
                    List<Map<String, Object>> rows) { }
}
