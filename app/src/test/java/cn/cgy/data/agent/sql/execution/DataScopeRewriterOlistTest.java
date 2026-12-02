package cn.cgy.data.agent.sql.execution;

import cn.cgy.data.agent.common.datascope.DataScopeContext;
import cn.cgy.data.agent.common.enums.DataScope;
import cn.cgy.data.agent.sql.execution.permission.DefaultPermissionRule;
import cn.cgy.data.agent.sql.execution.permission.PermissionRuleRegistry;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Olist 表的数据权限改写回归测试。
 * <p>
 * 重点覆盖：DEPT 注入 dept_id、SELF 注入 user_id、CTE、LEFT JOIN 只保留一个 ON。
 */
class DataScopeRewriterOlistTest {

    private final DataScopeRewriter rewriter = new DataScopeRewriter(
            new PermissionRuleRegistry(new DefaultPermissionRule(), List.of()));

    @Test
    void deptScopeInjectsIntoEveryOlistFactTable() {
        String sql = """
                SELECT o.order_id, SUM(oi.price) AS gmv
                FROM olist_orders o
                JOIN olist_order_items oi ON o.order_id = oi.order_id
                WHERE o.order_status = 'delivered'
                """;

        String rewritten = rewriter.rewrite(sql,
                new DataScopeContext(32L, DataScope.DEPT, List.of(404L)));

        assertThat(rewritten).contains("o.dept_id IN (404)");
        assertThat(rewritten).contains("oi.dept_id IN (404)");
    }

    @Test
    void selfScopeUsesUserId() {
        String rewritten = rewriter.rewrite(
                "SELECT COUNT(*) FROM olist_customers",
                new DataScopeContext(20L, DataScope.SELF, List.of()));

        assertThat(rewritten).contains("olist_customers.user_id = 20");
    }

    @Test
    void cteIsRewritten() {
        String rewritten = rewriter.rewrite(
                "WITH x AS (SELECT * FROM olist_orders) SELECT COUNT(*) FROM x",
                new DataScopeContext(32L, DataScope.DEPT, List.of(404L)));

        assertThat(rewritten).contains("olist_orders.dept_id IN (404)");
    }

    @Test
    void leftJoinKeepsSingleOnClause() {
        String sql = """
                SELECT c.customer_id, o.order_id
                FROM olist_customers c
                LEFT JOIN olist_orders o ON c.customer_id = o.customer_id
                """;

        String rewritten = rewriter.rewrite(sql,
                new DataScopeContext(32L, DataScope.DEPT, List.of(404L)));

        // JSqlParser 5.1 的 setOnExpression 会追加 ON；这里必须是 1 个 ON。
        assertThat(rewritten.split("\\bON\\b", -1).length - 1).isEqualTo(1);
        assertThat(rewritten).contains("AND o.dept_id IN (404)");
        assertThat(rewritten).contains("c.dept_id IN (404)");
    }

    @Test
    void allScopeLeavesSqlUntouched() {
        String sql = "SELECT COUNT(*) FROM olist_orders";
        assertThat(rewriter.rewrite(sql, new DataScopeContext(1L, DataScope.ALL, List.of())))
                .isEqualTo(sql);
    }
}
