package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.DataAgentFile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionFilePromptBuilderTest {

    @Test
    void groupsCurrentUploadsBeforeEarlierSessions() {
        DataAgentFile first = file("old-1", "上周报告.pdf", 11L);
        DataAgentFile second = file("old-2", "昨日数据.csv", 12L);
        DataAgentFile current = file("new-1", "本次说明.docx", null);

        String prompt = SessionFilePromptBuilder.append("基础指令",
                List.of(first, second, current), List.of("new-1"));

        assertTrue(prompt.startsWith("基础指令"));
        assertTrue(prompt.contains("本次新上传（1 个"));
        assertTrue(prompt.contains("历史文件（2 个"));
        assertTrue(prompt.indexOf("本次说明.docx") < prompt.indexOf("上周报告.pdf"));
        assertTrue(prompt.contains("第 1 轮（最早）"));
        assertTrue(prompt.contains("第 2 轮（最新）"));
        assertTrue(prompt.contains("fileId: new-1"));
    }

    @Test
    void leavesPromptAloneWithoutFiles() {
        assertEquals("基础指令", SessionFilePromptBuilder.append("基础指令", List.of(), List.of()));
    }

    private static DataAgentFile file(String id, String name, Long sessionId) {
        DataAgentFile file = new DataAgentFile();
        file.setFileId(id);
        file.setFileName(name);
        file.setFileType(name.substring(name.lastIndexOf('.') + 1));
        file.setSessionId(sessionId);
        return file;
    }
}
