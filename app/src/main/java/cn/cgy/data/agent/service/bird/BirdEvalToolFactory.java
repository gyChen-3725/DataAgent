package cn.cgy.data.agent.service.bird;

import cn.cgy.data.agent.service.bird.sqlite.SqliteSchemaProvider;
import cn.cgy.data.agent.service.bird.sqlite.SqliteQueryExecutor;
import cn.cgy.data.agent.tools.sql.DescribeTablesTool;
import cn.cgy.data.agent.tools.sql.ListTablesTool;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

/**
 * BIRD evaluation tool factory.
 *
 * <p>The bundle intentionally contains schema inspection and one dynamic SQL
 * verifier. Production SQL safety checks, permission rewrites, and result
 * truncation remain isolated in the regular data-agent.</p>
 */
@Service
public class BirdEvalToolFactory {

    private final ObjectMapper objectMapper;

    public BirdEvalToolFactory(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public BirdToolBundle create(String sqlitePath, String reviewContext,
                                 String questionId, String dbId) {
        SqliteSchemaProvider schemaProvider = new SqliteSchemaProvider(sqlitePath);
        SqliteQueryExecutor executor = new SqliteQueryExecutor(sqlitePath);

        return new BirdToolBundle(
                new ListTablesTool(schemaProvider),
                new DescribeTablesTool(schemaProvider),
                new BirdVerifySqlTool(sqlitePath, executor, reviewContext, objectMapper,
                        questionId, dbId)
        );
    }

    public String describeAllTables(String sqlitePath) {
        return new SqliteSchemaProvider(sqlitePath).describeAllTables();
    }

    public record BirdToolBundle(
            ListTablesTool listTablesTool,
            DescribeTablesTool describeTablesTool,
            BirdVerifySqlTool verifySqlTool
    ) {
    }
}
