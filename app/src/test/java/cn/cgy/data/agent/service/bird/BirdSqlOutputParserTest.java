package cn.cgy.data.agent.service.bird;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BirdSqlOutputParserTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsPlainSqlAndWithQueries() {
        assertEquals("SELECT COUNT(*) FROM cards",
                BirdSqlOutputParser.parse("  SELECT COUNT(*) FROM cards  ", mapper));
        assertEquals("WITH c AS (SELECT 1) SELECT * FROM c",
                BirdSqlOutputParser.parse("WITH c AS (SELECT 1) SELECT * FROM c", mapper));
    }

    @Test
    void acceptsJsonAndSqlCodeFenceWithoutNativeStructuredOutput() {
        assertEquals("SELECT 1",
                BirdSqlOutputParser.parse("{\"sql\":\"SELECT 1\",\"requestedColumns\":[]}", mapper));
        assertEquals("SELECT 1",
                BirdSqlOutputParser.parse("```sql\nSELECT 1\n```", mapper));
        assertEquals("SELECT 1",
                BirdSqlOutputParser.parse("`SELECT 1`", mapper));
    }

    @Test
    void rejectsProseAndThinkingTextInsteadOfGuessingAnAnswer() {
        assertThrows(IllegalArgumentException.class,
                () -> BirdSqlOutputParser.parse("The answer is SELECT 1", mapper));
        assertThrows(IllegalArgumentException.class,
                () -> BirdSqlOutputParser.parse("**思考**\nSELECT 1", mapper));
    }
}
