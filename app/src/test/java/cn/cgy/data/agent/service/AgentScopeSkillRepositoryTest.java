package cn.cgy.data.agent.service;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.model.Model;
import io.agentscope.core.skill.SkillFilter;
import io.agentscope.core.skill.repository.FileSystemSkillRepository;
import io.agentscope.core.tool.Toolkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AgentScopeSkillRepositoryTest {

    @TempDir Path root;

    @Test
    void registersLazySkillViewerAndFiltersDisabledSkill() throws Exception {
        writeSkill("enabled", "已启用的说明");
        writeSkill("disabled", "未启用的说明");
        FileSystemSkillRepository repository = new FileSystemSkillRepository(root, false);
        SkillFilter filter = SkillFilter.only("enabled");

        assertTrue(repository.getAllSkillNames().contains("enabled"));
        assertTrue(filter.isAllowed("enabled"));
        assertFalse(filter.isAllowed("disabled"));
        try (ReActAgent agent = ReActAgent.builder().name("skill-test")
                .model(mock(Model.class)).toolkit(new Toolkit())
                .skillRepository(repository).skillFilter(filter).build()) {
            assertTrue(agent.getToolkit().getToolNames().contains("load_skill_through_path"));
        }
    }

    private void writeSkill(String name, String instruction) throws Exception {
        Path directory = Files.createDirectory(root.resolve(name));
        Files.writeString(directory.resolve("SKILL.md"),
                "---\nname: " + name + "\ndescription: test\n---\n" + instruction);
    }
}
