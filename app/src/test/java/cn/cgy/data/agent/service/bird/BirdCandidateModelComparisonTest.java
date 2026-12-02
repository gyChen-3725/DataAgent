package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.prompt.BirdEvalPrompts;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.sql.workflow.SqlChecks;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import cn.cgy.data.agent.sql.workflow.SqlWorkflowTrace;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.extensions.model.openai.OpenAIChatModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/** A paired probe of candidate generation. The initial SQL is replayed and the same judge is used in both arms. */
@EnabledIfSystemProperty(named = "bird.candidate.compare.mode", matches = "offline|online")
class BirdCandidateModelComparisonTest {
    private static final String FLASH = "deepseek-v4-flash";
    private static final String PRO = "deepseek-v4-pro";
    private static final Duration BUDGET = Duration.ofSeconds(110);
    private static final List<Seed> SEEDS = List.of(new Seed("320", "20261202-023327-271417"),
            new Seed("326", "20261202-022815-314558"), new Seed("329", "20261202-024630-349102"));
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void comparesOnlyTheSecondCandidateModel() throws Exception {
        String mode = System.getProperty("bird.candidate.compare.mode");
        boolean online = "online".equals(mode);
        Path repo = Path.of(System.getProperty("bird.candidate.compare.repo")).toAbsolutePath();
        Path runs = repo.resolve("scripts/report/runs");
        Path dataset = repo.resolve("data/bird/mini-dev/data/mini_dev_sqlite.jsonl");
        var samples = new ArrayList<Sample>();
        for (Seed seed : SEEDS) {
            JsonNode archive = findQuestion(runs.resolve(seed.run()).resolve("predictions.jsonl"), seed.id());
            JsonNode q = findQuestion(dataset, seed.id());
            Path db = repo.resolve("../BIRD/dev_20240627/dev_databases").resolve(q.path("db_id").asText())
                    .resolve(q.path("db_id").asText() + ".sqlite").normalize();
            JsonNode trace = archive.path("workflow_trace");
            var sample = new Sample(seed.id(), seed.run(), trace.path("runId").asText(), trace.path("catalogRevision").asText(),
                    q.path("question").asText(), q.path("evidence").asText(), db, q.path("SQL").asText(),
                    trace.path("attempts").path(0).path("sql").asText(), trace.path("attempts").path(1).path("sql").asText());
            assertThat(sample.primarySql()).isNotBlank();
            assertThat(sample.cannedAlternate()).isNotBlank();
            assertThat(db).isRegularFile();
            samples.add(sample);
        }

        // Run an identical dry arm before any network requests. It checks all trigger data and references.
        for (Sample sample : samples) {
            var dry = runArm(sample, FLASH, null, null);
            assertThat(dry.trace().catalogRevision()).isEqualTo(sample.catalogRevision());
            assertThat(dry.candidatePromptSha256()).isNotBlank();
            assertThat(dry.primaryEx()).isFalse();
            assertThat(dry.selectedEx()).isTrue();
        }

        var flash = online ? liveModel(FLASH) : null;
        var pro = online ? liveModel(PRO) : null;
        Path report = Files.createTempDirectory(runs, "candidate-model-compare-").resolve("comparison.json");
        System.out.println("BIRD candidate model comparison: " + report);
        var pairs = new ArrayList<Pair>();
        for (int index = 0; index < samples.size(); index++) {
            var sample = samples.get(index);
            Arm left;
            Arm right;
            if (index % 2 == 0) {
                left = runArm(sample, FLASH, flash, flash);
                right = runArm(sample, PRO, pro, flash);
            } else {
                right = runArm(sample, PRO, pro, flash);
                left = runArm(sample, FLASH, flash, flash);
            }
            pairs.add(new Pair(sample.id(), sample.originalRun(), sample.primaryRunId(), left, right));
            mapper.writerWithDefaultPrettyPrinter().writeValue(report.toFile(), Map.of("mode", mode,
                    "candidateModels", List.of(FLASH, PRO), "judgeModel", FLASH, "maxLiveModelCalls", 12,
                    "pairs", pairs));
            assertThat(left.candidatePromptSha256()).isNotBlank().isEqualTo(right.candidatePromptSha256());
            assertThat(left.trace().catalogRevision()).isEqualTo(right.trace().catalogRevision());
        }
    }

    private Arm runArm(Sample sample, String candidateModel, SqlWorkflow.Generator candidate, SqlWorkflow.Generator judge) {
        String file = sample.db().toString();
        var sqlite = new SqliteQueryExecutor(file);
        var gold = sqlite.execute(sample.goldSql());
        assertThat(gold.ok() && !gold.rowsTruncated()).isTrue();
        var expected = rowSet(gold.rows());
        var route = new ReplayGenerator(sample, candidate, judge);
        var request = new SqlWorkflow.Request("SQLite", sample.id(), sample.question(), BirdEvalPrompts.COMMON_INSTRUCTIONS,
                sample.evidence(), 0, BUDGET, List.of(), true);
        long start = System.nanoTime();
        var result = new SqlWorkflow().runTimed(request, () -> SqliteSchemaProvider.catalog(file), route,
                (sql, remaining) -> {
                    var observation = sqlite.execute(sql, remaining);
                    return new SqlWorkflow.Execution<>(sql, observation.rowCount(), observation.rowsTruncated(), observation,
                            observation.ok() ? null : "SQLITE_EXECUTION",
                            observation.ok() ? null : SqlChecks.executionFailure("SQLite", observation.error()),
                            observation.columns(), observation.ok() && !observation.rowsTruncated() ? observation.rows() : null);
                }, (column, candidates) -> List.of());
        long duration = Duration.ofNanos(System.nanoTime() - start).toMillis();
        var alternate = result.trace().attempts().stream().filter(a -> a.phase().equals("ALTERNATE")).findFirst().orElse(null);
        boolean candidateEx = alternate != null && alternate.resultRows() != null
                && matches(expected, sqlite.execute(alternate.sql()));
        return new Arm(candidateModel, route.promptHash, route.liveCalls, duration,
                matches(expected, sqlite.execute(sample.primarySql())), candidateEx,
                result.success() && matches(expected, result.execution().result()), result.candidateSql(), result.trace());
    }

    private static boolean matches(Set<List<Object>> expected, SqliteQueryExecutor.ExecutionResult result) {
        return result.ok() && !result.rowsTruncated() && expected.equals(rowSet(result.rows()));
    }

    private static Set<List<Object>> rowSet(List<List<Object>> rows) {
        return rows.stream().map(row -> row.stream().map(value -> value instanceof Number number
                && Double.isFinite(number.doubleValue()) ? new BigDecimal(number.toString()).stripTrailingZeros() : value)
                .toList()).collect(Collectors.toSet());
    }

    private JsonNode findQuestion(Path jsonl, String id) throws IOException {
        JsonNode found = null;
        for (String line : Files.readAllLines(jsonl)) {
            if (line.isBlank()) continue;
            var row = mapper.readTree(line);
            if (id.equals(row.path("question_id").asText())) found = row;
        }
        if (found == null) throw new IllegalArgumentException("Missing question " + id + " in " + jsonl);
        return found;
    }

    private static SqlWorkflow.Generator liveModel(String model) {
        String apiKey = System.getenv("DEEPSEEK_API_KEY");
        if (apiKey == null || apiKey.isBlank() || "sk-local-dev-placeholder".equals(apiKey)) {
            throw new IllegalArgumentException("Online comparison requires DEEPSEEK_API_KEY in the test environment.");
        }
        return SqlWorkflow.modelGenerator(OpenAIChatModel.builder().apiKey(apiKey).baseUrl("https://api.deepseek.com")
                .modelName(model).stream(false).build(), 0.0, BUDGET);
    }

    private static String promptFingerprint(String instructions, String question) {
        try {
            var bytes = (instructions + "\0" + question).getBytes(StandardCharsets.UTF_8);
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Seed(String id, String run) { }

    private record Sample(String id, String originalRun, String primaryRunId, String catalogRevision, String question,
                          String evidence, Path db, String goldSql, String primarySql, String cannedAlternate) { }

    private record Pair(String questionId, String originalRun, String primaryRunId, Arm flash, Arm pro) { }

    private record Arm(String model, String candidatePromptSha256, int realModelCalls, long durationMs, boolean primaryEx,
                       boolean alternateEx, boolean selectedEx, String selectedSql, SqlWorkflowTrace trace) { }

    private static final class ReplayGenerator implements SqlWorkflow.Generator {
        private final Sample sample;
        private final SqlWorkflow.Generator candidate;
        private final SqlWorkflow.Generator judge;
        private int step;
        private int liveCalls;
        private String promptHash;

        private ReplayGenerator(Sample sample, SqlWorkflow.Generator candidate, SqlWorkflow.Generator judge) {
            this.sample = sample;
            this.candidate = candidate;
            this.judge = judge;
        }

        @Override
        public SqlWorkflow.Generation generate(String instructions, String question) {
            throw new AssertionError("The workflow must supply its remaining budget");
        }

        @Override
        public SqlWorkflow.Generation generate(String instructions, String question, Duration remaining) {
            return switch (++step) {
                case 1 -> new SqlWorkflow.Generation(sample.primarySql(), 0, 0);
                case 2 -> {
                    assertThat(question).contains("determine the output grain and aggregation key");
                    promptHash = promptFingerprint(instructions, question);
                    yield respond(candidate, sample.cannedAlternate(), instructions, question, remaining);
                }
                case 3 -> {
                    assertThat(instructions).startsWith("Choose the SQL");
                    yield respond(judge, "ALTERNATE", instructions, question, remaining);
                }
                default -> throw new AssertionError("Model call budget exceeded");
            };
        }

        private SqlWorkflow.Generation respond(SqlWorkflow.Generator live, String canned, String instructions,
                                               String question, Duration remaining) {
            if (live == null) return new SqlWorkflow.Generation(canned, 0, 0);
            liveCalls++;
            return live.generate(instructions, question, remaining);
        }
    }

}
