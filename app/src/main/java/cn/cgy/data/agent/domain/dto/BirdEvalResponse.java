package cn.cgy.data.agent.domain.dto;

import cn.cgy.data.agent.sql.workflow.SqlWorkflowTrace;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * BIRD 评测单题响应。
 */
public record BirdEvalResponse(
        boolean success,
        String sql,
        String error,
        long durationMs,
        @JsonInclude(JsonInclude.Include.NON_NULL) SqlWorkflowTrace workflowTrace
) {
    public BirdEvalResponse(boolean success, String sql, String error, long durationMs) {
        this(success, sql, error, durationMs, null);
    }
}
