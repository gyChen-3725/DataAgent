package cn.cgy.data.agent.sql.workflow;

public record SqlDiagnostic(String rule, Severity severity, String message, String fix) {
    public enum Severity { ERROR, WARNING, BLOCKED }

    public boolean repairable() {
        return severity == Severity.ERROR && fix != null && !fix.isBlank();
    }
}
