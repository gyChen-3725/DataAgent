package cn.cgy.data.agent.service.bird.sqlite;

import lombok.extern.slf4j.Slf4j;
import org.sqlite.ProgressHandler;
import org.sqlite.SQLiteConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Transparent SQLite executor for BIRD evaluation.
 *
 * <p>The SQL is passed to SQLite exactly as supplied. The database connection
 * is opened read-only so agent verification cannot change benchmark data.
 * SQL is not rewritten. Tool output keeps the total row count and a bounded
 * preview so exploratory queries do not flood the agent context.</p>
 */
@Slf4j
public class SqliteQueryExecutor {

    private static final int QUERY_TIMEOUT_SECONDS = 30;
    private static final int MAX_PREVIEW_ROWS = 100;
    private final String jdbcUrl;
    private final SQLiteConfig sqliteConfig;

    public SqliteQueryExecutor(String sqlitePath) {
        this.jdbcUrl = "jdbc:sqlite:" + sqlitePath;
        this.sqliteConfig = new SQLiteConfig();
        this.sqliteConfig.setReadOnly(true);
    }

    public ExecutionResult execute(String sql) {
        return execute(sql, Duration.ofSeconds(QUERY_TIMEOUT_SECONDS));
    }

    public ExecutionResult execute(String sql, Duration remaining) {
        long start = System.currentTimeMillis();
        Duration limit = remaining.compareTo(Duration.ofSeconds(QUERY_TIMEOUT_SECONDS)) < 0
                ? remaining : Duration.ofSeconds(QUERY_TIMEOUT_SECONDS);
        if (limit.isZero() || limit.isNegative()) {
            return ExecutionResult.error("SQLITE_TIMEOUT before execution", 0);
        }
        long deadline = System.nanoTime() + limit.toNanos();
        try (Connection connection = DriverManager.getConnection(jdbcUrl, sqliteConfig.toProperties());
             Statement statement = connection.createStatement()) {
            statement.setQueryTimeout((int) Math.max(1, limit.toSeconds()));
            ProgressHandler.setHandler(connection, 1_000, new ProgressHandler() {
                @Override
                protected int progress() {
                    return System.nanoTime() - deadline >= 0 ? 1 : 0;
                }
            });
            boolean hasResultSet = statement.execute(sql);
            if (!hasResultSet) {
                return ExecutionResult.error(
                        "The statement returned no result set.",
                        System.currentTimeMillis() - start);
            }
            try (ResultSet resultSet = statement.getResultSet()) {
                return readResult(resultSet, start);
            }
        } catch (Exception e) {
            log.debug("[bird-eval] sqlite execution failed: {}", e.getMessage());
            String error = System.nanoTime() - deadline >= 0 ? "SQLITE_TIMEOUT"
                    : e.getClass().getSimpleName() + ": " + e.getMessage();
            return ExecutionResult.error(error, System.currentTimeMillis() - start);
        }
    }

    private ExecutionResult readResult(ResultSet resultSet, long start) throws SQLException {
        ResultSetMetaData metadata = resultSet.getMetaData();
        int columnCount = metadata.getColumnCount();
        List<String> columns = new ArrayList<>(columnCount);
        for (int i = 1; i <= columnCount; i++) {
            columns.add(metadata.getColumnLabel(i));
        }

        List<List<Object>> rows = new ArrayList<>();
        long rowCount = 0;
        while (resultSet.next()) {
            rowCount++;
            if (rows.size() >= MAX_PREVIEW_ROWS) {
                continue;
            }
            List<Object> row = new ArrayList<>(columnCount);
            for (int i = 1; i <= columnCount; i++) {
                row.add(resultSet.getObject(i));
            }
            rows.add(row);
        }
        return ExecutionResult.success(columns, rows, rowCount,
                System.currentTimeMillis() - start);
    }

    /**
     * Neutral execution observation. All returned rows are retained and the SQL
     * itself is never modified.
     */
    public record ExecutionResult(
            boolean ok,
            String error,
            List<String> columns,
            List<List<Object>> rows,
            long rowCount,
            long durationMs,
            boolean rowsTruncated) {

        static ExecutionResult success(List<String> columns, List<List<Object>> rows,
                                       long rowCount,
                                       long durationMs) {
            return new ExecutionResult(true, null, columns, rows, rowCount,
                    durationMs, rowCount > rows.size());
        }

        static ExecutionResult error(String error, long durationMs) {
            return new ExecutionResult(false, error, List.of(), List.of(), 0, durationMs, false);
        }
    }
}
