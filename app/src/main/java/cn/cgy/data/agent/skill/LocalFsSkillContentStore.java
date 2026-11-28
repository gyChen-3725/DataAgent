package cn.cgy.data.agent.skill;

import cn.cgy.data.agent.domain.entities.DataAgentSkill;
import cn.cgy.data.agent.mapper.DataAgentSkillMapper;
import cn.cgy.data.agent.utils.FrontmatterUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Skill 内容存储（本地目录版，deploy.mode=standalone 或未配置时生效）。
 * <p>
 * 本地目录是权威源：上传复制到本地；定时扫描目录同步进 DB
 * （目录新增入库、目录删除清 DB 记录），用户手动放目录也能自动发现。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "deploy.mode", havingValue = "standalone", matchIfMissing = true)
public class LocalFsSkillContentStore implements SkillContentStore {

    private static final String SKILL_FILE = "SKILL.md";

    private final Path skillsDirectory;
    private final DataAgentSkillMapper skillMapper;

    public LocalFsSkillContentStore(@Value("${skills.directory}") String skillsDirectory,
                                    DataAgentSkillMapper skillMapper) {
        this.skillsDirectory = Path.of(skillsDirectory);
        this.skillMapper = skillMapper;
    }

    @Override
    public void save(String name, Path skillSourceDir) throws IOException {
        Path targetDir = skillsDirectory.resolve(name);
        if (Files.isDirectory(targetDir)) {
            FileSystemUtils.deleteRecursively(targetDir);
        }
        FileSystemUtils.copyRecursively(skillSourceDir.toFile(), targetDir.toFile());
    }

    @Override
    public void delete(String name) throws IOException {
        Path skillDir = skillsDirectory.resolve(name);
        if (Files.isDirectory(skillDir)) {
            FileSystemUtils.deleteRecursively(skillDir);
        }
    }

    @Override
    public String storedPath(String name) {
        return skillsDirectory.resolve(name).toAbsolutePath().toString();
    }

    /**
     * 目录 → DB：FS 有 DB 没有 → 插入（enabled=1）；FS 没有 DB 有 → 删除；
     * 两边都有 → 从 FS 更新 description / skillPath（保留 enabled）。
     */
    @Override
    public void sync() {
        if (!Files.isDirectory(skillsDirectory)) {
            log.warn("[SkillManager] skills 目录不存在: {}", skillsDirectory.toAbsolutePath());
            return;
        }

        List<String> fsNames = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(skillsDirectory, Files::isDirectory)) {
            for (Path dir : stream) {
                if (Files.isRegularFile(dir.resolve(SKILL_FILE))) {
                    fsNames.add(dir.getFileName().toString());
                }
            }
        } catch (IOException e) {
            log.warn("[SkillManager] 扫描 skills 目录失败: {}", e.toString());
        }

        List<DataAgentSkill> dbSkills = skillMapper.selectList(null);
        List<String> dbNames = dbSkills.stream().map(DataAgentSkill::getName).toList();

        for (String name : fsNames) {
            String absPath = skillsDirectory.resolve(name).toAbsolutePath().toString();
            String description = FrontmatterUtils.extractFromFile(
                    skillsDirectory.resolve(name).resolve(SKILL_FILE), "description");
            if (description == null) description = "";
            if (!dbNames.contains(name)) {
                DataAgentSkill entity = new DataAgentSkill();
                entity.setName(name);
                entity.setSkillPath(absPath);
                entity.setDescription(description);
                entity.setEnabled(1);
                entity.setFileName(null);
                skillMapper.insert(entity);
                log.info("[SkillManager] 存量 skill 入库: {} (enabled=1)", name);
            } else {
                DataAgentSkill existing = dbSkills.stream()
                        .filter(s -> s.getName().equals(name)).findFirst().orElse(null);
                if (existing != null) {
                    boolean descChanged = !description.equals(existing.getDescription());
                    boolean pathChanged = !absPath.equals(existing.getSkillPath());
                    if (descChanged || pathChanged) {
                        LambdaUpdateWrapper<DataAgentSkill> uw = new LambdaUpdateWrapper<DataAgentSkill>()
                                .eq(DataAgentSkill::getName, name);
                        if (descChanged) uw.set(DataAgentSkill::getDescription, description);
                        if (pathChanged) uw.set(DataAgentSkill::getSkillPath, absPath);
                        skillMapper.update(null, uw);
                    }
                }
            }
        }

        for (DataAgentSkill dbSkill : dbSkills) {
            if (!fsNames.contains(dbSkill.getName())) {
                skillMapper.delete(new LambdaQueryWrapper<DataAgentSkill>()
                        .eq(DataAgentSkill::getName, dbSkill.getName()));
                log.warn("[SkillManager] 孤儿 DB 记录已清理（目录不存在）: {}", dbSkill.getName());
            }
        }
    }
}
