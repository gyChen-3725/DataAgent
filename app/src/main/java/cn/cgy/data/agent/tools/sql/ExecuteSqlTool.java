package cn.cgy.data.agent.tools.sql;

import cn.cgy.data.agent.sql.execution.BusinessQueryExecutor;
import cn.cgy.data.agent.sql.execution.SqlResult;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Presents the shared business executor as the existing SQL tool. */
@Component
@RequiredArgsConstructor
public class ExecuteSqlTool {
    private static final int PREVIEW_ROWS = 20;
    private final BusinessQueryExecutor executor;

    @Tool(name = "executeSql",
            description = "执行只读 SELECT/WITH 查询并返回结果数据。" +
                    "模型只需提供 sql 参数；userId 由运行时注入，禁止自行提供。" +
                    "传错会收到 \"参数名错误\" 提示，必须改用 sql 重新调用。" +
                    "内部会强制做 SQL 安全校验（白名单/强制 LIMIT）和保守 EXPLAIN 预检查，" +
                    "明显的大表明细扫描或 JOIN 扩张会被拦截。" +
                    "若执行失败，会返回 error 字段——请根据错误信息重写 SQL（最多重试 3 次），" +
                    "常见错误：字段名拼错（参考 describeTables 输出）、表名错、JOIN 条件错。" +
                    "严禁写 INSERT/UPDATE/DELETE/DROP 等。")
    public String executeSql(
            @ToolParam(description = "要执行的 SELECT 或 WITH 查询语句（建议先用 validateSql 校验拿安全 SQL）。参数名必须是 sql")
            String sql,
            @ToolParam(description = "用户身份标识。参数名必须是 userId，由框架自动注入真实值", required = false)
            String userId) {
        var execution = executor.executeReadOnly(sql, userId);
        return execution.result() == null ? execution.message() : format(execution.result());
    }

    // ── LLM 友好的输出格式化 ──

    private String format(SqlResult r) {
        StringBuilder sb = new StringBuilder();
        if (!r.success()) {
            sb.append("❌ 执行失败（耗时 ").append(r.durationMs()).append("ms）：")
                    .append(r.error()).append('\n');
            sb.append("执行的 SQL：\n```sql\n").append(r.executedSql()).append("\n```\n");
            sb.append("请根据上述报错重写 SQL（最多重试 3 次）。")
                    .append("常见原因：字段名拼错、表名错、JOIN 条件错、类型不兼容。")
                    .append("建议重新调用 describeTables 确认真实字段名；")
                    .append("如果 JOIN 结果异常放大，请先按主表分页或对子表聚合后再 JOIN。");
            return sb.toString().trim();
        }

        sb.append("✅ 执行成功（耗时 ").append(r.durationMs())
                .append("ms，返回 ").append(r.rowCount()).append(" 行")
                .append(r.truncated() ? "，已截断到 max-rows 上限" : "")
                .append("）\n\n");
        sb.append("执行的 SQL：\n```sql\n").append(r.executedSql()).append("\n```\n\n");

        if (r.rowCount() == 0) {
            sb.append("结果：成功返回 0 行。当前过滤条件和可见范围内无匹配记录。\n")
                    .append("仅在证据表明字面值格式或关联有误时修正查询，保留用户要求的过滤条件。");
            return sb.toString().trim();
        }

        sb.append("结果（").append(r.rowCount()).append("行");
        if (r.rowCount() > PREVIEW_ROWS) {
            sb.append("，预览前 ").append(PREVIEW_ROWS).append(" 行");
        }
        sb.append("）：\n\n").append(renderTable(r.columns(), r.rows(), PREVIEW_ROWS));

        if (r.rowCount() > PREVIEW_ROWS) {
            sb.append("\n\n⚠ 共 ").append(r.rowCount()).append(" 行，仅展示前 ").append(PREVIEW_ROWS)
                    .append(" 行，剩余 ").append(r.rowCount() - PREVIEW_ROWS).append(" 行未在上下文中展示——")
                    .append("如需明细请按主表稳定排序分页重查，并注明当前页范围；")
                    .append("如是一对多关系，请优先对子表聚合成数量/金额/最新时间后再 JOIN，")
                    .append("用户点名某条主记录时再按主键二次查询明细；")
                    .append("如是分析/汇总任务，请改写为聚合 SQL（GROUP BY + SUM/COUNT/AVG）后重新查询，")
                    .append("不要试图从预览行里手算总量或均值。");
        }
        return sb.toString().trim();
    }

    private String renderTable(List<String> columns, List<Map<String, Object>> rows, int preview) {
        StringBuilder sb = new StringBuilder();
        sb.append("| ").append(String.join(" | ", columns)).append(" |\n");
        sb.append("|").append("---|".repeat(columns.size())).append("\n");
        int n = Math.min(preview, rows.size());
        for (int i = 0; i < n; i++) {
            Map<String, Object> row = rows.get(i);
            sb.append("| ");
            List<String> vals = new ArrayList<>(columns.size());
            for (String c : columns) {
                vals.add(renderCell(row.get(c)));
            }
            sb.append(String.join(" | ", vals)).append(" |\n");
        }
        return sb.toString().trim();
    }

    private String renderCell(Object v) {
        if (v == null) return "NULL";
        String s = String.valueOf(v);
        s = s.replace("|", "\\|").replace("\r", " ").replace("\n", " ").replace("\t", " ");
        return truncate(s, 200);
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

}
