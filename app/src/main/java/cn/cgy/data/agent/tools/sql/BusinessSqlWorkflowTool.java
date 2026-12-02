package cn.cgy.data.agent.tools.sql;

import cn.cgy.data.agent.sql.business.BusinessQueryService;
import cn.cgy.data.agent.sql.business.BusinessQueryService.AnalysisRequest;
import cn.cgy.data.agent.sql.business.BusinessQueryService.QueryAnswer;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/** Binds the Agent's query tool to the current conversation and model. */
@RequiredArgsConstructor
public class BusinessSqlWorkflowTool {
    private final BusinessQueryService queries;
    private final String conversationId;
    private final SqlWorkflow.Generator generator;

    @Tool(name = "queryBusinessData", description = "按自然语言需求查询业务库，返回经过权限与脱敏处理的结果。"
            + "提交完整的指标、时间范围、过滤条件、粒度和输出列要求。绘图或趋势分析时填 analysis，返回结果引用供下游使用。")
    public QueryAnswer query(
            @ToolParam(description = "完整的业务查询需求，以自然语言描述") String question,
            @ToolParam(description = "系统注入的登录用户身份", required = false) String userId,
            @ToolParam(description = "用户明确要求的输出列别名，按输出顺序填写，未明确指定时省略", required = false)
            List<String> expectedColumns,
            @ToolParam(description = "绘图或趋势分析的指标、粒度及实际单位。直接查询数据时省略", required = false)
            AnalysisRequest analysis) {
        return queries.query(conversationId, question, userId, expectedColumns, analysis, generator);
    }
}
