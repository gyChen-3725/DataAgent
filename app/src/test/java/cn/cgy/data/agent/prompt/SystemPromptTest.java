package cn.cgy.data.agent.prompt;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptTest {

    @Test
    void sharedModeUsesOnlyItsRegisteredQueryAndResultTools() {
        assertThat(SystemPrompt.build("用户上下文", true))
                .contains("queryBusinessData", "result_analysis", "summarizeBusinessSeries", "renderBusinessTrend",
                        "readBusinessResult", "当前数据源的时间锚点", "成功返回零行")
                .doesNotContain("listTables", "describeTables", "validateSql", "executeSql")
                .endsWith("用户上下文");
    }

    @Test
    void legacyModeUsesOnlyItsRegisteredQueryTools() {
        assertThat(SystemPrompt.build(null))
                .contains("listTables", "describeTables", "validateSql", "executeSql", "成功返回零行")
                .doesNotContain("queryBusinessData", "result_analysis", "readBusinessResult", "去掉部分条件");
    }
}
