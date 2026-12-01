package cn.cgy.data.agent.service.bird;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Extracts one final SQL statement from an agent's text response. */
final class BirdSqlOutputParser {

    private static final Pattern FENCED = Pattern.compile(
            "(?s)^```(?:sql|sqlite|json)?[ \\t]*\\R(.*?)\\R```[ \\t]*$");
    private static final Pattern SQL_START = Pattern.compile("(?is)^(?:SELECT|WITH)\\b.*");

    private BirdSqlOutputParser() {
    }

    static String parse(String response, ObjectMapper mapper) {
        String text = response == null ? "" : response.trim();
        Matcher fenced = FENCED.matcher(text);
        if (fenced.matches()) {
            text = fenced.group(1).trim();
        } else if (text.length() > 2 && text.startsWith("`") && text.endsWith("`")) {
            text = text.substring(1, text.length() - 1).trim();
        }

        if (text.startsWith("{") && text.endsWith("}")) {
            try {
                JsonNode root = mapper.readTree(text);
                JsonNode sql = root.get("sql");
                if (sql != null && sql.isTextual()) {
                    text = sql.asText().trim();
                }
            } catch (Exception e) {
                throw new IllegalArgumentException("Final answer is invalid JSON", e);
            }
        }

        if (!SQL_START.matcher(text).matches()) {
            throw new IllegalArgumentException("Final answer is not one SQL SELECT/WITH statement");
        }
        return text;
    }
}
