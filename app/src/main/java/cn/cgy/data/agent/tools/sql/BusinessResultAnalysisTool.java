package cn.cgy.data.agent.tools.sql;

import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService;
import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService.Chart;
import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService.Preview;
import cn.cgy.data.agent.sql.business.BusinessResultAnalysisService.Summary;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/** Binds result analysis tools to the current Agent conversation. */
@RequiredArgsConstructor
public class BusinessResultAnalysisTool {
    private final BusinessResultAnalysisService analysis;
    private final String conversationId;

    @Tool(name = "readBusinessResult", description = "当用户还需要表格时，从已授权 SQL 结果引用读取最多 20 行预览。")
    public Preview read(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        return analysis.read(conversationId, resultId, userId);
    }

    @Tool(name = "summarizeBusinessSeries", description = "读取已授权 SQL 结果引用，计算有序序列的各点之和、首末值及峰谷，供趋势回答使用。")
    public Summary summarize(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "结果中用作横轴的列") String labelColumn,
            @ToolParam(description = "结果中用作指标的列") String valueColumn,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        return analysis.summarize(conversationId, resultId, labelColumn, valueColumn, userId);
    }

    @Tool(name = "renderBusinessTrend", description = "从指定 SQL 结果引用读取同一组列生成折线图。图表失败时使用同一 resultId 重试。")
    public Chart render(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "与摘要一致的横轴列") String labelColumn,
            @ToolParam(description = "与摘要一致的指标列") String valueColumn,
            @ToolParam(description = "可选的图表标题", required = false) String title,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        return analysis.render(conversationId, resultId, labelColumn, valueColumn, title, userId);
    }
}
