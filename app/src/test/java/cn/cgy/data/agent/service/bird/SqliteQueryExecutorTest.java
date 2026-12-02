package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteQueryExecutorTest {

    @TempDir
    Path tempDir;

    @Test
    void preservesFullRowCountButBoundsToolPreviewAndRejectsWrites() throws Exception {
        Path database = tempDir.resolve("bird.sqlite");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE sample(id INTEGER)");
            for (int i = 0; i < 120; i++) {
                statement.execute("INSERT INTO sample VALUES (" + i + ")");
            }
        }

        SqliteQueryExecutor executor = new SqliteQueryExecutor(database.toString());
        var result = executor.execute("SELECT id FROM sample ORDER BY id");
        assertTrue(result.ok());
        assertEquals(120, result.rowCount());
        assertEquals(100, result.rows().size());
        assertTrue(result.rowsTruncated());
        assertEquals(0L, ((Number) result.rows().get(0).get(0)).longValue());

        assertFalse(executor.execute("INSERT INTO sample VALUES (120)").ok());
        assertEquals(120L, ((Number) executor.execute("SELECT COUNT(*) FROM sample")
                .rows().get(0).get(0)).longValue());

        ObjectMapper mapper = new ObjectMapper();
        BirdVerifySqlTool tool = new BirdVerifySqlTool(
                database.toString(), executor, "", mapper, "q0", "demo");
        var observation = mapper.readTree(tool.verifySql("SELECT id FROM sample ORDER BY id",
                java.util.List.of()));
        assertTrue(observation.path("passed").asBoolean());
        assertTrue(observation.path("execution").path("rowsTruncated").asBoolean());
    }

    @Test
    void interruptsSqliteWithinTheAttemptBudget() throws Exception {
        Path database = tempDir.resolve("timeout.sqlite");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + database);
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE sample(id INTEGER)");
        }
        var executor = new SqliteQueryExecutor(database.toString());
        var expired = executor.execute("""
                WITH RECURSIVE numbers(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM numbers WHERE n < 1000000000)
                SELECT sum(n) FROM numbers
                """, Duration.ofMillis(30));
        assertFalse(expired.ok());
        assertEquals("SQLITE_TIMEOUT", expired.error());
        assertTrue(expired.durationMs() < 1_500);
        assertTrue(executor.execute("SELECT 1").ok());
    }
}
