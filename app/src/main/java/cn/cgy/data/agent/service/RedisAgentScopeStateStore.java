package cn.cgy.data.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import io.agentscope.core.state.AgentStateStore;
import io.agentscope.core.state.State;
import io.agentscope.core.util.JsonCodec;
import io.agentscope.core.util.JsonUtils;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Shared AgentScope state for cluster deployments. Conversation locking is handled by the controller. */
public final class RedisAgentScopeStateStore implements AgentStateStore {

    private static final String PREFIX = "dodo:agentscope:state:";
    private static final String ITEM = "item:";
    private static final String LIST = "list:";

    private final StringRedisTemplate redis;
    private final JsonCodec codec = JsonUtils.getJsonCodec();

    public RedisAgentScopeStateStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void save(String userId, String sessionId, String stateKey, State state) {
        redis.opsForHash().put(sessionKey(userId, sessionId), ITEM + stateKey, codec.toJson(state));
        indexSession(userId, sessionId);
    }

    @Override
    public void save(String userId, String sessionId, String stateKey, List<? extends State> states) {
        List<String> encoded = states.stream().map(codec::toJson).toList();
        redis.opsForHash().put(sessionKey(userId, sessionId), LIST + stateKey, codec.toJson(encoded));
        indexSession(userId, sessionId);
    }

    @Override
    public <T extends State> Optional<T> get(String userId, String sessionId,
                                              String stateKey, Class<T> type) {
        Object value = redis.opsForHash().get(sessionKey(userId, sessionId), ITEM + stateKey);
        return value == null ? Optional.empty() : Optional.of(codec.fromJson(value.toString(), type));
    }

    @Override
    public <T extends State> List<T> getList(String userId, String sessionId,
                                              String stateKey, Class<T> type) {
        Object value = redis.opsForHash().get(sessionKey(userId, sessionId), LIST + stateKey);
        if (value == null) return List.of();
        List<String> encoded = codec.fromJson(value.toString(), new TypeReference<>() { });
        List<T> result = new ArrayList<>(encoded.size());
        for (String item : encoded) result.add(codec.fromJson(item, type));
        return result;
    }

    @Override
    public boolean exists(String userId, String sessionId) {
        return Boolean.TRUE.equals(redis.hasKey(sessionKey(userId, sessionId)));
    }

    @Override
    public void delete(String userId, String sessionId) {
        redis.delete(sessionKey(userId, sessionId));
        redis.opsForSet().remove(indexKey(userId), sessionId);
    }

    @Override
    public void delete(String userId, String sessionId, String stateKey) {
        String key = sessionKey(userId, sessionId);
        redis.opsForHash().delete(key, ITEM + stateKey, LIST + stateKey);
        if (!Boolean.TRUE.equals(redis.hasKey(key))) {
            redis.opsForSet().remove(indexKey(userId), sessionId);
        }
    }

    @Override
    public Set<String> listSessionIds(String userId) {
        Set<String> ids = redis.opsForSet().members(indexKey(userId));
        return ids == null ? Set.of() : Set.copyOf(ids);
    }

    private void indexSession(String userId, String sessionId) {
        redis.opsForSet().add(indexKey(userId), sessionId);
    }

    private static String sessionKey(String userId, String sessionId) {
        return PREFIX + encoded(userId) + ":" + encoded(sessionId);
    }

    private static String indexKey(String userId) {
        return PREFIX + encoded(userId) + ":sessions";
    }

    private static String encoded(String value) {
        if (value == null) value = "";
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
