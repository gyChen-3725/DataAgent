package cn.cgy.data.agent.sql.workflow;

import java.util.List;

/** Diagnostic data for the local BIRD endpoint. It carries SQL drafts but no result rows. */
public record SqlWorkflowTrace(String runId, String catalogRevision, int contextChars, int modelCalls,
                               long inputTokens, long outputTokens, int maxRepairs, long timeoutMs,
                               String stopReason, List<Attempt> attempts, boolean secondCandidateEnabled,
                               Selection selection) {
    public record Attempt(int number, String sql, int inputTokens, int outputTokens,
                          Long resultRows, Long executionMs, List<SqlDiagnostic> diagnostics, String phase) { }

    public record Selection(String trigger, String outcome, int selectedAttempt) { }
}
