package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.DataAgentFile;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Formats current and earlier uploads for the AgentScope model prompt. */
public final class SessionFilePromptBuilder {

    private SessionFilePromptBuilder() { }

    public static String append(String instructions, List<DataAgentFile> files,
                                List<String> currentFileIds) {
        if (files == null || files.isEmpty()) return instructions;
        Set<String> current = currentFileIds == null ? Set.of() : new LinkedHashSet<>(currentFileIds);
        List<DataAgentFile> newFiles = new ArrayList<>();
        Map<Long, List<DataAgentFile>> history = new LinkedHashMap<>();
        for (DataAgentFile file : files) {
            if (current.contains(file.getFileId())) {
                newFiles.add(file);
            } else {
                history.computeIfAbsent(file.getSessionId(), ignored -> new ArrayList<>()).add(file);
            }
        }

        List<String> lines = new ArrayList<>();
        lines.add(instructions);
        lines.add("## 当前会话文件（重要）");
        lines.add("");
        if (newFiles.isEmpty()) {
            lines.add("（本次无新文件上传，仅可追问以下历史文件）");
        } else {
            lines.add("### 本次新上传（" + newFiles.size() + " 个，是一个整体）");
            lines.add(renderGroup(newFiles));
        }
        lines.add("");

        if (!history.isEmpty()) {
            int count = history.values().stream().mapToInt(List::size).sum();
            lines.add("### 历史文件（" + count + " 个，按上传轮次分组，从旧到新）");
            int index = 0;
            for (Map.Entry<Long, List<DataAgentFile>> entry : history.entrySet()) {
                index++;
                String tag = entry.getKey() == null ? "未知轮次" : "第 " + index + " 轮";
                if (entry.getKey() != null && history.size() > 1) {
                    if (index == 1) tag += "（最早）";
                    else if (index == history.size()) tag += "（最新）";
                }
                lines.add("【" + tag + "，" + entry.getValue().size() + " 个】");
                lines.add(renderGroup(entry.getValue()));
                lines.add("");
            }
        }

        lines.add("【触发规则】");
        lines.add("- 用户说“这个/这些/它们/总结一下/讲了什么/分析下”等指代词或泛指时，默认指【本次新上传】整组，逐个调用 analyzeFile(fileId, question) 加载");
        lines.add("- 用户说“上一篇/上一个/刚才的文档”时，默认指【历史文件】里最新一轮的全部");
        lines.add("- 用户明确指定文件名或序号时，按指定文件加载");
        lines.add("- 问题未明示文件但语义上可能指文件时，尝试调用 analyzeFile");
        lines.add("- 普通闲聊无需读取文件");
        return String.join("\n", lines);
    }

    private static String renderGroup(List<DataAgentFile> group) {
        List<String> rows = new ArrayList<>();
        for (int i = 0; i < group.size(); i++) {
            DataAgentFile file = group.get(i);
            rows.add((i + 1) + ". fileId: " + file.getFileId()
                    + "，文件名: " + file.getFileName() + "，类型: " + file.getFileType());
        }
        return String.join("\n", rows);
    }
}
