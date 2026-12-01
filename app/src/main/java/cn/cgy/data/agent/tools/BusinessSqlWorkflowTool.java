package cn.cgy.data.agent.tools;

import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SqlResult;
import cn.cgy.data.agent.service.SchemaCatalogService;
import cn.cgy.data.agent.service.SqlWorkflow;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Adapts a business question to the same SQL workflow used by BIRD. */
public class BusinessSqlWorkflowTool {
    private static final int PREVIEW_ROWS = 20;
    private static final String INSTRUCTIONS = """
            Use the business definitions in context and select only values requested by the user.
            Determine the output grain before joining. Avoid multiplying measures when joining detail tables.
            User and department permissions are applied by the executor. Do not add permission predicates.
            """;

    private final SqlWorkflow workflow;
    private final SchemaCatalogService catalog;
    private final ExecuteSqlTool executor;
    private final SqlWorkflow.Generator generator;
    private final String conversationId;
    private final int maxRepairs;

    public BusinessSqlWorkflowTool(SqlWorkflow workflow, SchemaCatalogService catalog, ExecuteSqlTool executor,
                                   SqlWorkflow.Generator generator, String conversationId, int maxRepairs) {
        this.workflow = workflow;
        this.catalog = catalog;
        this.executor = executor;
        this.generator = generator;
        this.conversationId = conversationId;
        this.maxRepairs = maxRepairs;
    }

    @Tool(name = "queryBusinessData", description = "按自然语言需求查询业务库，返回经过权限与脱敏处理的结果。"
            + "提交完整的指标、时间范围、过滤条件、粒度和输出列要求。需要图表或计算时复用结果。")
    public QueryAnswer query(
            @ToolParam(description = "完整的业务查询需求，以自然语言描述") String question,
            @ToolParam(description = "系统注入的登录用户身份", required = false) String userId) {
        if (question == null || question.isBlank() || userId == null || !userId.matches("[1-9][0-9]{0,18}")) {
            return new QueryAnswer(null, "INVALID_REQUEST", null, List.of(), List.of(), 0, false);
        }
        var request = new SqlWorkflow.Request("MySQL", conversationId, question, INSTRUCTIONS, null, maxRepairs);
        var result = workflow.run(request, () -> context(question), generator, sql -> execute(sql, userId));
        if (!result.success()) {
            return new QueryAnswer(result.runId(), result.errorCode(), null, List.of(), List.of(), 0, false);
        }
        SqlResult data = result.execution().result();
        int previewSize = Math.min(data.rows().size(), PREVIEW_ROWS);
        return new QueryAnswer(result.runId(), null, result.candidateSql(), data.columns(),
                data.rows().subList(0, previewSize), data.rowCount(), data.truncated() || previewSize < data.rowCount());
    }

    private SqlWorkflow.Context context(String question) {
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        List<Mschema.FkDef> keys = new ArrayList<>();
        for (var entry : catalog.listAll()) {
            Map<String, Mschema.FieldDef> fields = new LinkedHashMap<>();
            entry.columns().forEach((name, col) -> fields.put(name, new Mschema.FieldDef(
                    col.type() == null ? "" : col.type(), "PRI".equalsIgnoreCase(col.key()),
                    col.isNullable(), col.comment(), List.of())));
            tables.put(entry.name(), new Mschema.TableDef(entry.description(), fields));
            entry.desc().foreignKeys().forEach(key -> keys.add(
                    new Mschema.FkDef(entry.name(), key.column(), key.refTable(), key.refColumn())));
        }
        String normalized = question.toLowerCase(Locale.ROOT);
        var glossary = catalog.glossary().stream().filter(term ->
                normalized.contains(term.term().toLowerCase(Locale.ROOT)) || term.synonyms().stream()
                        .anyMatch(synonym -> normalized.contains(synonym.toLowerCase(Locale.ROOT)))).toList();
        return new SqlWorkflow.Context(new Mschema("business", tables, keys), glossary);
    }

    private SqlWorkflow.Execution<SqlResult> execute(String sql, String userId) {
        var execution = executor.executeReadOnly(sql, userId);
        if (execution.rejected()) {
            return new SqlWorkflow.Execution<>(null, 0, false, null, "QUERY_REJECTED", null);
        }
        var data = execution.result();
        String error = data.error();
        String hint = error != null && (error.startsWith("字段或表不存在：") || error.startsWith("SQL 语法错误："))
                ? error.lines().findFirst().orElse(null) : null;
        return new SqlWorkflow.Execution<>(data.executedSql(), data.rowCount(), data.truncated(), data,
                data.success() ? null : "QUERY_FAILED", hint);
    }

    public record QueryAnswer(String runId, String error, String sql, List<String> columns,
                              List<Map<String, Object>> rows, long rowCount, boolean truncated) { }
}
