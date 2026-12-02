package cn.cgy.data.agent.tools;

import cn.cgy.data.agent.service.BusinessResultStore;
import cn.cgy.data.agent.service.SchemaCatalogService;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Computes a trend summary and chart from the same authorized snapshot. */
public class BusinessResultAnalysisTool {
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"')\\]]+");
    private static final int PREVIEW_ROWS = 20;
    private final String conversationId;
    private final BusinessResultStore results;
    private final SchemaCatalogService catalog;
    private final ExecuteSqlTool executor;
    private final McpSyncClient charts;

    public BusinessResultAnalysisTool(String conversationId, BusinessResultStore results, SchemaCatalogService catalog,
                                      ExecuteSqlTool executor, McpSyncClient charts) {
        this.conversationId = conversationId;
        this.results = results;
        this.catalog = catalog;
        this.executor = executor;
        this.charts = charts;
    }

    @Tool(name = "readBusinessResult", description = "当用户还需要表格时，从已授权 SQL 结果引用读取最多 20 行预览。")
    public Preview read(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        try {
            var snapshot = authorized(resultId, userId);
            int size = Math.min(PREVIEW_ROWS, snapshot.rows().size());
            return new Preview(resultId, null, snapshot.reference(), snapshot.rows().subList(0, size),
                    !snapshot.reference().complete() || size < snapshot.rows().size());
        } catch (ResultException error) {
            return new Preview(resultId, error.getMessage(), null, List.of(), false);
        }
    }

    @Tool(name = "summarizeBusinessSeries", description = "读取已授权 SQL 结果引用，计算有序序列的各点之和、首末值及峰谷，供趋势回答使用。")
    public Summary summarize(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "结果中用作横轴的列") String labelColumn,
            @ToolParam(description = "结果中用作指标的列") String valueColumn,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        try {
            var series = series(resultId, labelColumn, valueColumn, userId);
            var points = series.points();
            var byValue = Comparator.comparing(Point::value);
            return new Summary(resultId, null, series.snapshot().reference().metadata(), points.size(),
                    points.stream().map(Point::value).reduce(BigDecimal.ZERO, BigDecimal::add),
                    points.getFirst(), points.getLast(), points.stream().min(byValue).orElseThrow(),
                    points.stream().max(byValue).orElseThrow());
        } catch (ResultException error) {
            return new Summary(resultId, error.getMessage(), null, 0, null, null, null, null, null);
        }
    }

    @Tool(name = "renderBusinessTrend", description = "从指定 SQL 结果引用读取同一组列生成折线图。图表失败时使用同一 resultId 重试。")
    public Chart render(
            @ToolParam(description = "queryBusinessData 返回的 result.id") String resultId,
            @ToolParam(description = "与摘要一致的横轴列") String labelColumn,
            @ToolParam(description = "与摘要一致的指标列") String valueColumn,
            @ToolParam(description = "可选的图表标题", required = false) String title,
            @ToolParam(description = "由运行时注入的用户身份", required = false) String userId) {
        try {
            var series = series(resultId, labelColumn, valueColumn, userId);
            if (charts == null) return new Chart(resultId, "CHART_UNAVAILABLE", null);
            var metadata = series.snapshot().reference().metadata();
            String metric = metadata == null ? valueColumn : metadata.metric();
            String axis = metadata == null ? valueColumn : metric + " (" + metadata.unit() + ")";
            var data = series.points().stream().map(point -> Map.<String, Object>of("time", point.label(),
                    "value", point.value())).toList();
            var request = new McpSchema.CallToolRequest("generate_line_chart", Map.of("data", data,
                    "axisXTitle", labelColumn, "axisYTitle", axis,
                    "title", title == null || title.isBlank() || title.length() > 200 ? metric : title.strip()));
            var response = charts.callTool(request);
            String url = chartUrl(response);
            if (url == null) return new Chart(resultId, "CHART_FAILED", null);
            authorized(resultId, userId);
            return new Chart(resultId, null, url);
        } catch (ResultException error) {
            return new Chart(resultId, error.getMessage(), null);
        } catch (RuntimeException error) {
            return new Chart(resultId, "CHART_FAILED", null);
        }
    }

    private Series series(String resultId, String labelColumn, String valueColumn, String userId) {
        var snapshot = authorized(resultId, userId);
        if (!snapshot.reference().complete()) throw new ResultException("INCOMPLETE_RESULT");
        if (labelColumn == null || valueColumn == null || labelColumn.equals(valueColumn)
                || !snapshot.reference().columns().containsAll(List.of(labelColumn, valueColumn))) {
            throw new ResultException("INVALID_COLUMNS");
        }
        var points = new ArrayList<Point>();
        var labels = new HashSet<String>();
        for (Map<String, Object> row : snapshot.rows()) {
            String label = Objects.toString(row.get(labelColumn), "").strip();
            if (label.isEmpty() || label.length() > 200 || !labels.add(label)) throw new ResultException("INVALID_SERIES");
            try {
                var value = new BigDecimal(Objects.toString(row.get(valueColumn), ""));
                if (!Double.isFinite(value.doubleValue())) throw new NumberFormatException();
                points.add(new Point(label, value));
            } catch (NumberFormatException e) {
                throw new ResultException("INVALID_SERIES");
            }
        }
        if (points.isEmpty()) throw new ResultException("EMPTY_RESULT");
        return new Series(snapshot, points);
    }

    private BusinessResultStore.Snapshot authorized(String resultId, String userId) {
        var snapshot = results.find(resultId, conversationId, userId);
        if (snapshot == null) throw new ResultException("RESULT_UNAVAILABLE");
        if (!executor.canReuse(snapshot.access()) || !snapshot.reference().catalogRevision().equals(catalog.snapshot().revision())) {
            results.invalidate(snapshot);
            throw new ResultException("RESULT_STALE");
        }
        if (results.find(resultId, conversationId, userId) != snapshot) throw new ResultException("RESULT_UNAVAILABLE");
        return snapshot;
    }

    private static String chartUrl(McpSchema.CallToolResult response) {
        if (response == null || Boolean.TRUE.equals(response.isError()) || response.content() == null) return null;
        for (var content : response.content()) {
            if (content instanceof McpSchema.TextContent text) {
                var match = URL.matcher(text.text());
                if (match.find()) {
                    var uri = URI.create(match.group());
                    if (uri.getHost() != null && uri.getUserInfo() == null) return uri.toString();
                }
            }
        }
        return null;
    }

    public record Point(String label, BigDecimal value) { }

    public record Summary(String resultId, String error, BusinessResultStore.Metadata metadata, int pointCount,
                          BigDecimal sum, Point first, Point last, Point min, Point max) { }

    public record Chart(String resultId, String error, String chartUrl) { }

    public record Preview(String resultId, String error, BusinessResultStore.Reference result,
                          List<Map<String, Object>> rows, boolean truncated) { }

    private record Series(BusinessResultStore.Snapshot snapshot, List<Point> points) { }

    private static final class ResultException extends RuntimeException {
        private ResultException(String code) { super(code); }
    }
}
