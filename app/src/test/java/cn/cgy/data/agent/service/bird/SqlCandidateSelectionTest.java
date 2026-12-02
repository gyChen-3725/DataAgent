package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.domain.dto.BirdEvalRequest;
import cn.cgy.data.agent.domain.dto.BirdEvalResponse;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.sql.workflow.SqlDiagnostic;
import cn.cgy.data.agent.sql.workflow.SqlWorkflow;
import cn.cgy.data.agent.sql.workflow.SqlWorkflowTrace;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.model.ChatResponse;
import io.agentscope.core.model.Model;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.nio.file.Files;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SqlCandidateSelectionTest {
    private static final String QUESTION = "Which college has the most majors? Return each college and its number of majors.";
    private static final String PRIMARY = """
            WITH counts AS (
                SELECT ma.college, COUNT(*) AS n FROM member me
                JOIN major ma ON me.link_to_major = ma.major_id GROUP BY ma.college
            ) SELECT college, n FROM counts WHERE n = (SELECT MAX(n) FROM counts)
            """.strip();

    @TempDir Path temp;
    private Path db;

    @BeforeEach
    void fixture() throws Exception {
        db = temp.resolve("practice.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE major(major_id INTEGER PRIMARY KEY, college TEXT)");
            statement.execute("CREATE TABLE member(id INTEGER PRIMARY KEY, link_to_major INTEGER REFERENCES major(major_id))");
            statement.execute("INSERT INTO major VALUES (1, 'A'), (2, 'B'), (3, 'B')");
            statement.execute("INSERT INTO member VALUES (1, 1), (2, 1), (3, 1), (4, 2), (5, 3)");
            statement.execute("CREATE TABLE expense(expense_id INTEGER PRIMARY KEY, expense_description TEXT)");
            statement.execute("INSERT INTO expense VALUES (1, 'Water, pizza'), (2, 'Water, ice'), (3, 'Pizza')");
        }
    }

    @Test
    void selectsDistinctEntityCountInsideCte() {
        String alternate = PRIMARY.replace("COUNT(*)", "COUNT(DISTINCT ma.major_id)");
        var response = ask(true, QUESTION, PRIMARY, alternate);
        assertThat(response.sql()).isEqualTo(alternate);
        assertThat(response.workflowTrace().selection()).isEqualTo(new SqlWorkflowTrace.Selection("ENTITY_GRAIN", "GRAIN_EVIDENCE", 2));
        assertThat(response.workflowTrace().attempts()).extracting(SqlWorkflowTrace.Attempt::phase)
                .containsExactly("PRIMARY", "ALTERNATE");
    }

    @Test
    void countOfTheJoinedSourcePrimaryKeyAlsoTriggersEntitySelection() {
        String first = PRIMARY.replace("COUNT(*)", "COUNT(me.id)");
        String alternate = PRIMARY.replace("COUNT(*)", "COUNT(DISTINCT ma.major_id)");
        var answer = ask(true, QUESTION, first, alternate);
        assertThat(answer.sql()).isEqualTo(alternate);
        assertThat(answer.workflowTrace().selection()).isEqualTo(new SqlWorkflowTrace.Selection("ENTITY_GRAIN", "GRAIN_EVIDENCE", 2));
    }

    @Test
    void selectsSplitItemsWhileCountingRecords() {
        String primary = "SELECT expense_description, COUNT(*) AS n FROM expense GROUP BY expense_description ORDER BY n DESC, expense_description LIMIT 1";
        String alternate = """
                WITH RECURSIVE parts(expense_id, item, rest) AS (
                  SELECT expense_id, '', expense_description || ',' FROM expense
                  UNION ALL SELECT expense_id, trim(substr(rest, 1, instr(rest, ',') - 1)),
                    substr(rest, instr(rest, ',') + 1) FROM parts WHERE rest <> ''
                ) SELECT item, COUNT(DISTINCT expense_id) AS n FROM parts
                  WHERE item <> '' GROUP BY item ORDER BY n DESC, item LIMIT 1
                """.strip();
        var response = ask(true, "Which item appears on the most purchase records? Return item and count.", primary, alternate);
        assertThat(response.sql()).isEqualTo(alternate);
        assertThat(response.workflowTrace().selection()).isEqualTo(new SqlWorkflowTrace.Selection("LIST_GRAIN", "GRAIN_EVIDENCE", 2));

        String question = "For each item, how many times was it bought?";
        var defined = askWithEvidence(true, question, "An item is an individual thing in a purchase record.", primary, alternate);
        assertThat(defined.sql()).isEqualTo(alternate);
        assertThat(defined.workflowTrace().selection().trigger()).isEqualTo("LIST_GRAIN");
        var unrelated = askWithEvidence(true, question, "A purchase has one payment record.", primary);
        assertThat(unrelated.workflowTrace().selection()).isNull();
    }

    @Test
    void unprovenDisagreementSpendsOnlyOneComparisonAndKeepsPrimaryIfUncertain() {
        String alternate = """
                WITH unique_majors AS (SELECT DISTINCT ma.major_id, ma.college FROM member me
                  JOIN major ma ON me.link_to_major = ma.major_id),
                counts AS (SELECT college, COUNT(*) AS n FROM unique_majors GROUP BY college)
                SELECT college, n FROM counts WHERE n = (SELECT MAX(n) FROM counts)
                """.strip();
        var response = ask(true, QUESTION, PRIMARY, alternate, "UNCERTAIN");
        assertThat(response.sql()).isEqualTo(PRIMARY);
        assertThat(response.workflowTrace().selection().outcome()).isEqualTo("INCONCLUSIVE");
        assertThat(response.workflowTrace().attempts()).extracting(SqlWorkflowTrace.Attempt::phase)
                .containsExactly("PRIMARY", "ALTERNATE", "COMPARISON");
        assertThat(response.workflowTrace().modelCalls()).isEqualTo(3);
    }

    @Test
    void identicalResultsAndInvalidAlternativesKeepPrimary() {
        var identical = ask(true, QUESTION, PRIMARY, PRIMARY.replace("COUNT(*)", "COUNT(1)"));
        assertThat(identical.sql()).isEqualTo(PRIMARY);
        assertThat(identical.workflowTrace().selection().outcome()).isEqualTo("SAME_RESULT");
        var invalid = ask(true, QUESTION, PRIMARY, "SELECT 1; SELECT 2");
        assertThat(invalid.sql()).isEqualTo(PRIMARY);
        assertThat(invalid.workflowTrace().selection().outcome()).isEqualTo("ALTERNATE_FAILED");
        assertThat(invalid.workflowTrace().attempts().getLast().resultRows()).isNull();
    }

    @Test
    void rowCountIntentAndDisabledConfigurationAvoidExtraCalls() {
        assertThat(ask(true, "How many members are in each college?", PRIMARY).workflowTrace().selection()).isNull();
        assertThat(ask(false, QUESTION, PRIMARY).workflowTrace().modelCalls()).isEqualTo(1);
        assertThat(ask(true, "Find colleges missing a name", "SELECT college FROM major WHERE 0")
                .workflowTrace().modelCalls()).isEqualTo(1);
    }

    @Test
    void anAlternativeRejectedByTheBusinessPolicyCannotReachComparisonOrOutput() {
        String alternate = PRIMARY.replace("COUNT(*)", "COUNT(DISTINCT ma.major_id)");
        var calls = new AtomicInteger();
        var result = new SqlWorkflow().run(new SqlWorkflow.Request("MySQL", "test", QUESTION, "", null, 2,
                        Duration.ofSeconds(5), List.of("college", "n"), true),
                () -> SqliteSchemaProvider.catalog(db.toString()),
                (context, question) -> new SqlWorkflow.Generation(calls.getAndIncrement() == 0 ? PRIMARY : alternate, 1, 1),
                sql -> sql.equals(PRIMARY) ? new SqlWorkflow.Execution<>(sql, 1, false, "permitted", null, null,
                        List.of("college", "n")) : new SqlWorkflow.Execution<>(null, 0, false, null, "QUERY_REJECTED",
                        new SqlDiagnostic("QUERY_POLICY_REJECTED", SqlDiagnostic.Severity.BLOCKED, "Blocked", null), List.of()));
        assertThat(result.success()).isTrue();
        assertThat(result.execution().result()).isEqualTo("permitted");
        assertThat(result.trace().selection().outcome()).isEqualTo("ALTERNATE_REJECTED");
        assertThat(result.selectedDiagnostics()).isEmpty();
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    @EnabledIfSystemProperty(named = "bird.grain.replay.report", matches = ".+")
    void replaysSavedBirdPredictionsAgainstTheOriginalDatabase() throws Exception {
        db = Path.of(System.getProperty("bird.grain.replay.database"));
        assertThat(db).isRegularFile();
        var mapper = new ObjectMapper();
        var report = mapper.readTree(Path.of(System.getProperty("bird.grain.replay.report")).toFile());
        for (var sample : List.of(Map.entry("320", "count_distinct_major"),
                Map.entry("326", "split_items_count_distinct_records"))) {
            var row = report.path("questions").path(sample.getKey());
            String primary = row.path("predicted").path("sql").asText();
            String alternate = row.path("variants").path(sample.getValue()).path("sql").asText();
            assertReplay(row, primary, alternate);
        }
        String capture = System.getProperty("bird.grain.replay.predictions");
        if (capture != null) {
            for (String line : Files.readAllLines(Path.of(capture))) {
                JsonNode captured = mapper.readTree(line);
                if (!"320".equals(captured.path("question_id").asText())) continue;
                String primary = captured.path("workflow_trace").path("attempts").path(0).path("sql").asText();
                assertThat(primary).contains("COUNT(m.member_id)");
                assertReplay(report.path("questions").path("320"), primary,
                        primary.replace("COUNT(m.member_id)", "COUNT(DISTINCT maj.major_id)"));
                return;
            }
            throw new IllegalArgumentException("Question 320 is missing from the online capture");
        }
    }

    private void assertReplay(JsonNode row, String primary, String alternate) {
        var answer = ask(true, row.path("question").asText(), primary, alternate);
        assertThat(answer.workflowTrace().selection().outcome()).isEqualTo("GRAIN_EVIDENCE");
        assertThat(answer.sql()).isEqualTo(alternate);
        var sqlite = new SqliteQueryExecutor(db.toString());
        var actual = sqlite.execute(answer.sql());
        var expected = sqlite.execute(row.path("gold").path("sql").asText());
        assertThat(actual.ok() && expected.ok()).isTrue();
        assertThat(new HashSet<>(actual.rows())).isEqualTo(new HashSet<>(expected.rows()));
    }

    private BirdEvalResponse ask(boolean enabled, String question, String... responses) {
        return askWithEvidence(enabled, question, null, responses);
    }

    private BirdEvalResponse askWithEvidence(boolean enabled, String question, String evidence, String... responses) {
        Model model = mock(Model.class);
        var calls = new AtomicInteger();
        when(model.stream(any(), any(), any())).thenAnswer(call -> {
            int attempt = calls.getAndIncrement();
            assertThat(attempt).isLessThan(responses.length);
            return Flux.just(new ChatResponse("fixture", List.of(TextBlock.builder().text(responses[attempt]).build()),
                    null, Map.of(), null));
        });
        var mapper = new ObjectMapper();
        var service = new BirdEvalService(new BirdEvalToolFactory(mapper), mapper, new SqlWorkflow());
        ReflectionTestUtils.setField(service, "chatModel", model);
        ReflectionTestUtils.setField(service, "workflowEnabled", true);
        ReflectionTestUtils.setField(service, "workflowRepairs", 2);
        ReflectionTestUtils.setField(service, "secondCandidateEnabled", enabled);
        var response = service.evalQuestion(new BirdEvalRequest("case", "practice", question, evidence, db.toString(), null));
        assertThat(response.success()).isTrue();
        assertThat(calls.get()).isEqualTo(responses.length);
        return response;
    }
}
