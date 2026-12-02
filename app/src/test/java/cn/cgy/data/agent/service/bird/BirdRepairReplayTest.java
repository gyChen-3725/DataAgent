package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.controller.BirdEvalController;
import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.sql.workflow.SqlDiagnostic;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "bird.repair.replay.mode", matches = "offline|online")
class BirdRepairReplayTest {
    private static final String QUESTION_ID = "217";
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void replaysCapturedSyntaxErrorThroughTheBirdWorkflow() throws IOException {
        String mode = System.getProperty("bird.repair.replay.mode");
        Path repo = Path.of(System.getProperty("bird.repair.replay.repo")).toAbsolutePath();
        Path capture = repo.resolve(System.getProperty("bird.repair.replay.capture"));
        JsonNode source = questionFrom(capture);
        String firstSql = source.path("workflow_trace").path("attempts").path(0).path("sql").asText();
        assertThat(firstSql).isNotBlank();

        JsonNode question = questionFrom(repo.resolve("data/bird/mini-dev/data/mini_dev_sqlite.jsonl"));
        Path db = repo.resolve("../BIRD/dev_20240627/dev_databases/financial/financial.sqlite").normalize();
        assertThat(db).isRegularFile();
        var sqlite = new SqliteQueryExecutor(db.toString());
        var gold = sqlite.execute(question.path("SQL").asText());
        assertThat(gold.ok()).as(gold.error()).isTrue();
        assertThat(gold.rowsTruncated()).isFalse();

        var service = new BirdEvalService(new BirdEvalToolFactory(mapper), mapper, new SqlWorkflow());
        ReflectionTestUtils.setField(service, "workflowEnabled", true);
        ReflectionTestUtils.setField(service, "workflowRepairs", 1);
        String modelName = System.getenv().getOrDefault("DEEPSEEK_MODEL", "deepseek-v4-flash");
        Model live = "online".equals(mode) ? configuredModel(service, modelName) : null;

        var invocations = new AtomicInteger();
        var realCalls = new AtomicInteger();
        Model replay = mock(Model.class);
        when(replay.stream(any(), any(), any())).thenAnswer(call -> {
            int attempt = invocations.incrementAndGet();
            if (attempt == 1) {
                return response(firstSql);
            }
            assertThat(attempt).isEqualTo(2);
            if (live != null) {
                realCalls.incrementAndGet();
                return live.stream(call.getArgument(0), call.getArgument(1), call.getArgument(2));
            }
            return response(firstSql.replaceFirst("REPLACE\\(REPLACE\\(", ""));
        });
        ReflectionTestUtils.setField(service, "chatModel", replay);

        var answer = new BirdEvalController(service).question(new BirdEvalRequest(QUESTION_ID, "financial",
                question.path("question").asText(), question.path("evidence").asText(), db.toString(), null));
        var prediction = answer.success() ? sqlite.execute(answer.sql()) : null;
        boolean strictEx = prediction != null && prediction.ok() && !prediction.rowsTruncated()
                && rowSet(prediction.rows()).equals(rowSet(gold.rows()));
        Path report = Files.createTempDirectory(repo.resolve("scripts/report/runs"), "repair-replay-217-")
                .resolve("repair-replay.json");
        mapper.writerWithDefaultPrettyPrinter().writeValue(report.toFile(), Map.of(
                "questionId", QUESTION_ID, "mode", mode, "model", live == null ? "offline-fixture" : modelName,
                "originalRunId", source.path("workflow_trace").path("runId").asText(),
                "realModelCalls", realCalls.get(), "strictEx", strictEx, "response", answer));
        System.out.println("BIRD repair replay report: " + report);

        var trace = answer.workflowTrace();
        assertThat(trace.attempts().getFirst().resultRows()).isNull();
        assertThat(trace.attempts().getFirst().diagnostics()).extracting(SqlDiagnostic::rule)
                .containsExactly("SQL_SYNTAX_ERROR");
        assertThat(trace.modelCalls()).isEqualTo(2);
        assertThat(realCalls.get()).isEqualTo(live == null ? 0 : 1);
        assertThat(trace.stopReason()).isEqualTo("SUCCEEDED");
        assertThat(strictEx).as("Strict EX for BIRD question %s", QUESTION_ID).isTrue();
    }

    private JsonNode questionFrom(Path jsonl) throws IOException {
        try (var lines = Files.lines(jsonl)) {
            return lines.filter(line -> !line.isBlank()).map(this::parse)
                    .filter(row -> QUESTION_ID.equals(row.path("question_id").asText())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Missing BIRD question " + QUESTION_ID + " in " + jsonl));
        }
    }

    private JsonNode parse(String json) {
        try {
            return mapper.readTree(json);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Set<List<Object>> rowSet(List<List<Object>> rows) {
        return rows.stream().map(row -> row.stream()
                .map(value -> value instanceof Number number && Double.isFinite(number.doubleValue())
                        ? new BigDecimal(number.toString()).stripTrailingZeros() : value)
                .toList()).collect(Collectors.toSet());
    }

    private Model configuredModel(BirdEvalService service, String modelName) {
        String apiKey = System.getenv("DEEPSEEK_API_KEY");
        if (apiKey == null || apiKey.isBlank() || apiKey.equals("sk-local-dev-placeholder")) {
            throw new IllegalArgumentException("Online replay requires DEEPSEEK_API_KEY in the test process environment.");
        }
        ReflectionTestUtils.setField(service, "apiKey", apiKey);
        ReflectionTestUtils.setField(service, "baseUrl", "https://api.deepseek.com");
        ReflectionTestUtils.setField(service, "model", modelName);
        service.init();
        return (Model) ReflectionTestUtils.getField(service, "chatModel");
    }

    private Flux<ChatResponse> response(String sql) {
        return Flux.just(new ChatResponse("replay", List.of(TextBlock.builder().text(sql).build()),
                null, Map.of(), null));
    }
}
