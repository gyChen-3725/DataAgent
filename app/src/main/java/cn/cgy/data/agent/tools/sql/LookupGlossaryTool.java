package cn.cgy.data.agent.tools.sql;

import cn.cgy.data.agent.sql.schema.GlossaryLookup;
import cn.cgy.data.agent.sql.schema.SchemaCatalog.GlossaryDesc;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.util.Assert;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 业务术语口径查询工具，编程式注册。不走 @Tool 注解（description 必须编译时常量），
 * 改用 FunctionToolCallback 构建，把 YAML 术语列表拼进 description，让 LLM 直接看到所有术语名。
 * 用精确匹配而非向量检索：口径必须一术语一标准答案，模糊检索会出错。
 */
public final class LookupGlossaryTool {

    private LookupGlossaryTool() {
    }

    /**
     * 工具描述模板，%s 为术语列表注入位置。
     */
    private static final String TOOL_DESCRIPTION_TEMPLATE = """
            查询业务术语的标准口径（含定义 + 可复用 SQL 片段 + 同义词）。
            
            何时使用本工具：
            - 用户需要指标定义，或查询需要确认业务口径时
            - 需要确认业务相对时间时，查当前数据源中登记的时间锚点或对应术语
            
            <可用术语列表>
            %s
            </可用术语列表>
            
            传入上述术语名或其同义词即可命中。未命中会返回全部术语供你重试。
            """;

    /**
     * 工具入参。
     */
    public record GlossaryInput(
            @ToolParam(description = "当前字典中列出的术语名或同义词", required = true)
            String term) {
    }

    /**
     * 将 Catalog 的匹配结果格式化成 Agent 工具响应。
     */
    public static class GlossaryFunction implements Function<GlossaryInput, String> {

        private final GlossaryLookup lookup;
        private final List<GlossaryDesc> allTerms;

        public GlossaryFunction(List<GlossaryDesc> terms) {
            this.allTerms = terms == null ? List.of() : terms;
            this.lookup = new GlossaryLookup(allTerms);
        }

        @Override
        public String apply(GlossaryInput input) {
            if (input == null || input.term() == null || input.term().isBlank()) {
                return "入参为空，请必须传入具体术语名（如 \"活跃客户\"），参考工具说明中的可用术语列表，再次尝试调用本工具。";
            }
            String trimmed = input.term().trim();
            GlossaryDesc hit = lookup.find(trimmed);
            return hit != null ? format(hit) : formatMiss(trimmed);
        }

        private String format(GlossaryDesc g) {
            StringBuilder sb = new StringBuilder();
            sb.append("【术语】").append(g.term()).append("\n\n");
            if (g.description() != null && !g.description().isBlank()) {
                sb.append("【标准口径】").append(g.description()).append("\n\n");
            }
            if (g.sqlFragment() != null && !g.sqlFragment().isBlank()) {
                sb.append("【SQL 片段（可直接复用）】\n").append(g.sqlFragment()).append("\n\n");
            }
            if (!g.synonyms().isEmpty()) {
                sb.append("【同义词】").append(String.join("、", g.synonyms())).append('\n');
            }
            return sb.toString().trim();
        }

        private String formatMiss(String query) {
            if (allTerms.isEmpty()) {
                return "未找到术语「" + query + "」的标准口径。当前 glossary 为空——"
                        + "可能是 schema 字典未正确加载，请检查 data-agent.schema.file 指向的 glossary section。";
            }
            StringBuilder sb = new StringBuilder();
            sb.append("未找到术语「").append(query).append("」的标准口径。\n\n");
            sb.append("当前已登记的术语（用准确名或同义词重试）：\n");
            for (GlossaryDesc g : allTerms) {
                sb.append("- ").append(g.term());
                if (!g.synonyms().isEmpty()) {
                    sb.append("（同义词：").append(String.join("/", g.synonyms())).append("）");
                }
                sb.append('\n');
            }
            return sb.toString().trim();
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {

        private List<GlossaryDesc> terms = new ArrayList<>();

        public Builder terms(List<GlossaryDesc> terms) {
            this.terms = terms == null ? new ArrayList<>() : terms;
            return this;
        }

        /**
         * 构建 ToolCallback，把术语列表拼进 description。
         */
        public ToolCallback build() {
            Assert.notEmpty(this.terms, "glossary 术语列表不能为空——请检查 data-agent.schema.file 指向的 glossary section");

            String termsBlock = formatTermsList(this.terms);
            return FunctionToolCallback.builder("lookupGlossary", new GlossaryFunction(this.terms))
                    .description(TOOL_DESCRIPTION_TEMPLATE.formatted(termsBlock))
                    .inputType(GlossaryInput.class)
                    .build();
        }

        /**
         * 把术语列表渲染为紧凑格式，每个术语一行附带同义词。
         */
        private static String formatTermsList(List<GlossaryDesc> terms) {
            StringBuilder sb = new StringBuilder();
            for (GlossaryDesc g : terms) {
                sb.append("- ").append(g.term());
                if (!g.synonyms().isEmpty()) {
                    sb.append("（同义词：").append(String.join("、", g.synonyms())).append("）");
                }
                sb.append('\n');
            }
            return sb.toString().trim();
        }
    }
}
