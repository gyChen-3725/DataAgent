package cn.cgy.data.agent.sql.execution;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.datascope.DataScopeResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/** Executes business queries through the same read-only, authorization and masking policy. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BusinessQueryExecutor {
    private static final Pattern CATALOG_TOKEN = Pattern.compile("[A-Za-z0-9_]{1,64}");

    private final SqlSafetyGuard guard;
    private final DataScopeResolver dataScopeResolver;
    private final DataScopeRewriter dataScopeRewriter;
    private final ExplainPrecheckService explainPrecheckService;
    private final ReadOnlyQueryRunner queryRunner;
    private final SensitiveFilter sensitiveFilter;

    @Value("${data-agent.data-permission.enabled:false}")
    private boolean dataPermissionEnabled;

    /** Shared execution boundary. Rows are returned only after masking. */
    public Execution executeReadOnly(String sql, String userId) {
        if (StringUtils.isBlank(sql)) {
            return new Execution(null, true, "❌ 参数错误：sql 为空。本工具只接受模型提供的 `sql` 参数。" +
                    "请重新调用 executeSql，把 SQL 语句放在 `sql` 参数中。");
        }

        log.info("[DataAgent] executeSql 入参 | userId={}, sql={}", userId, sql);

        // 1. 强制校验兜底
        ValidationResult vr = guard.validate(sql);
        if (!vr.valid()) {
            return new Execution(null, true, "❌ 已拦截（未执行）。原因：" + vr.reason()
                    + "\n请根据原因重写 SQL：统计问题优先改为 GROUP BY 聚合；明细问题先按主表稳定分页；"
                    + "一对多明细请先聚合或按主键二次钻取，不要一次性展开大结果集。");
        }
        String safeSql = vr.safeSql();

        // 2. 数据权限改写
        Long uid = parseUserId(userId);
        if (uid == null) {
            log.error("[DataAgent] executeSql userId 未注入（值={}），运行时工具参数注入异常", userId);
            return new Execution(null, true,
                    "❌ 内部错误：用户身份未注入，无法执行 SQL。请告知用户稍后重试，若持续出现请重新登录。");
        }
        String finalSql;
        DataScopeContext appliedScope = null;
        if (!dataPermissionEnabled) {
            finalSql = safeSql;
        } else {
            try {
                appliedScope = dataScopeResolver.resolve(uid);
                finalSql = dataScopeRewriter.rewrite(safeSql, appliedScope);
            } catch (DataScopeRewriter.RewriteException e) {
                log.warn("[DataAgent] 数据权限改写失败（已拦截）：{}", e.getMessage());
                return new Execution(null, true, "❌ 已拦截（数据权限改写失败）。原因：" + e.getMessage()
                        + "\n请检查 SQL 语法并重写。若涉及 LEFT JOIN 受权限控制表，请将右表过滤条件放入 JOIN ON，"
                        + "或先过滤右表子查询后再 LEFT JOIN；如果业务只需要有匹配数据，请改用 INNER JOIN。");
            }
        }

        // 3. 执行计划预检查
        ExplainPrecheckService.PrecheckResult precheck = explainPrecheckService.check(finalSql);
        if (!precheck.allowed()) {
            log.warn("[DataAgent] EXPLAIN 预检查拦截 | reason={} | sql={}",
                    precheck.reason(), truncate(finalSql, 300));
            return new Execution(null, true, "❌ 已拦截（EXPLAIN 预检查）。原因：" + precheck.reason()
                    + "\n请重写 SQL：统计问题优先用 GROUP BY 聚合；明细问题增加选择性 WHERE，"
                    + "并按主表主键或时间字段稳定分页；一对多关系请先对子表聚合后 JOIN，"
                    + "或先查主键列表再按主键二次钻取。");
        }

        // 4. 执行
        SqlResult result = queryRunner.execute(finalSql);

        // 5. 敏感字段脱敏
        if (result.success()) {
            sensitiveFilter.mask(result.columnMetas(), result.rows());
        }

        // 6. 审计
        if (result.success()) {
            log.info("[DataAgent] SQL OK | rows={} truncated={} cost={}ms | sql={}",
                    result.rowCount(), result.truncated(), result.durationMs(), truncate(finalSql, 300));
        } else {
            log.warn("[DataAgent] SQL FAIL | cost={}ms err={} | sql={}",
                    result.durationMs(), truncate(result.error(), 300), truncate(finalSql, 300));
        }

        return new Execution(result, false, result.error(), result.success() ? new Access(uid, appliedScope) : null);
    }

    public boolean canReuse(Access access) {
        if (access == null || dataPermissionEnabled != (access.scope() != null)) return false;
        if (!dataPermissionEnabled) return true;
        try {
            return access.equals(new Access(access.userId(), dataScopeResolver.resolve(access.userId())));
        } catch (RuntimeException error) {
            log.debug("[DataAgent] result scope is unavailable | reason={}", error.getClass().getSimpleName());
            return false;
        }
    }

    public record Execution(SqlResult result, boolean rejected, String message, Access access) {
        public Execution(SqlResult result, boolean rejected, String message) {
            this(result, rejected, message, null);
        }
    }

    public record Access(Long userId, DataScopeContext scope) {
        public Access {
            if (scope != null) {
                scope = new DataScopeContext(scope.userId(), scope.scope(), scope.deptIdList().stream().distinct().sorted().toList());
            }
        }
    }

    /** The inputs are normalized enum candidates from the reviewed catalog, not question text. */
    public List<String> probeVisibleValues(String table, String column, List<String> candidates, String userId) {
        if (!dataPermissionEnabled || candidates.isEmpty() || candidates.size() > 6
                || !CATALOG_TOKEN.matcher(table).matches() || !CATALOG_TOKEN.matcher(column).matches()
                || candidates.stream().anyMatch(value -> !CATALOG_TOKEN.matcher(value).matches())) {
            return List.of();
        }
        String values = candidates.stream().map(value -> "'" + value + "'")
                .collect(java.util.stream.Collectors.joining(", "));
        String sql = "SELECT DISTINCT `" + column + "` FROM `" + table + "` WHERE `" + column
                + "` IN (" + values + ") LIMIT 6";
        try {
            Execution execution = executeReadOnly(sql, userId);
            SqlResult result = execution.result();
            if (result == null || !result.success()) {
                return List.of();
            }
            return result.rows().stream().map(row -> row.get(column)).filter(Objects::nonNull)
                    .map(Object::toString).filter(value -> candidates.stream().anyMatch(value::equalsIgnoreCase))
                    .distinct().toList();
        } catch (RuntimeException e) {
            log.warn("[DataAgent] scoped value probe unavailable | field={}.{} | reason={}",
                    table, column, e.getClass().getSimpleName());
            return List.of();
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /**
     * userId 字符串 → Long。空或非数字返回 null，
     * 调用方收到 null 后直接 fail-fast 返回错误，避免 dataScopeResolver 误抛"未登录"。
     */
    private static Long parseUserId(String userId) {
        if (userId == null || userId.isBlank() || "default".equalsIgnoreCase(userId)) {
            return null;
        }
        try {
            return Long.parseLong(userId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
