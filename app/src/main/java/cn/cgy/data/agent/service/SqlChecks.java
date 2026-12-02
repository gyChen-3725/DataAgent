package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.dto.SqlDiagnostic;
import cn.cgy.data.agent.domain.dto.SqlDiagnostic.Severity;
import cn.cgy.data.agent.domain.entities.Mschema;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.PlainSelect;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Result checks shared by business and benchmark SQL. Only explicit contracts and known SQL errors can request a repair. */
public final class SqlChecks {
    private static final Pattern ALIASED_MEASURE = Pattern.compile(
            "(?i)\\b(SUM|AVG)\\s*\\(\\s*(?!DISTINCT\\b)([a-z_][a-z0-9_]*)\\s*\\.");
    private static final Pattern SLASH_DATE = Pattern.compile(
            "'(?:\\d{4}/\\d{1,2}/\\d{1,2}|\\d{1,2}/\\d{1,2}/\\d{4})'");

    private SqlChecks() { }

    public static List<SqlDiagnostic> projection(List<String> requested, List<String> columns) {
        if (requested.isEmpty()) {
            return List.of();
        }
        if (requested.stream().anyMatch(name -> name == null || name.isBlank())) {
            return List.of(error("PROJECTION_CONTRACT", "The requested column list contains a blank name.", null));
        }
        String output = "Return exactly these column aliases in order: " + String.join(", ", requested);
        if (requested.size() != columns.size()) {
            return List.of(error("PROJECTION_COUNT",
                    "Expected " + requested.size() + " columns but received " + columns.size() + ".", output));
        }
        var expectedNames = requested.stream().map(SqlChecks::aliasKey).toList();
        var actualNames = columns.stream().map(SqlChecks::aliasKey).toList();
        if (expectedNames.contains("") || expectedNames.stream().distinct().count() != expectedNames.size()) {
            return List.of(error("PROJECTION_CONTRACT", "Requested output aliases must be distinct and contain a letter or number.", null));
        }
        if (expectedNames.equals(actualNames)) {
            return List.of();
        }
        boolean sameNames = expectedNames.stream().sorted().toList().equals(actualNames.stream().sorted().toList());
        return List.of(error(sameNames ? "PROJECTION_ORDER" : "PROJECTION_NAME",
                "Unexpected output columns: " + columns, output));
    }

    public static SqlDiagnostic executionFailure(String dialect, String detail) {
        String message = oneLine(detail);
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.startsWith("sqlite_timeout") || lower.contains("[sqlite_interrupt]")) {
            return error("DATABASE_TIMEOUT", message, null);
        }
        if ("SQLite".equals(dialect) && lower.contains("[sqlite_error]")) {
            if (lower.contains("no such column") || lower.contains("ambiguous column name")
                    || lower.contains("no such table")) {
                return error("SQL_SCHEMA_ERROR", message, "Use the catalog to correct and qualify the referenced table or column.");
            }
            if (lower.contains("syntax error") || lower.contains("incomplete input")) {
                return error("SQL_SYNTAX_ERROR", message, "Correct the syntax for SQLite and preserve the requested results.");
            }
        }
        if ("MySQL".equals(dialect)) {
            if (message.startsWith("数据库拒绝访问：")) {
                return new SqlDiagnostic("DATABASE_PERMISSION_DENIED", Severity.BLOCKED,
                        "The database denied access to the query.", null);
            }
            if (message.startsWith("字段或表不存在：")) {
                return error("SQL_SCHEMA_ERROR", message, "Use the catalog to correct and qualify the referenced table or column.");
            }
            if (message.startsWith("SQL 语法错误：")) {
                return error("SQL_SYNTAX_ERROR", message, "Correct the syntax for MySQL and preserve the requested results.");
            }
        }
        return error("DATABASE_EXECUTION_ERROR", message, null);
    }

    static List<SqlDiagnostic> review(String dialect, String sql, SqlCatalog catalog, long rows) {
        List<SqlDiagnostic> warnings = new ArrayList<>();
        if (rows == 0) {
            warnings.add(warning("EMPTY_RESULT", "The query executed successfully and returned zero rows.",
                    "Verify filter literals and joins if rows were expected. An empty result may be correct."));
        }
        if ("SQLite".equals(dialect) && SLASH_DATE.matcher(sql).find()) {
            warnings.add(warning("DATE_LITERAL_FORMAT", "A date-like string literal uses slashes.",
                    "Compare the literal with the matched column's observed format before changing it."));
        }
        String fanout = potentialFanout(sql, catalog.schema());
        if (fanout != null) {
            warnings.add(warning("JOIN_FANOUT", fanout,
                    "Check the measure's grain. Aggregate the joined detail to the intended key if it can repeat the measure."));
        }
        return warnings;
    }

    private static String potentialFanout(String sql, Mschema schema) {
        if (!ALIASED_MEASURE.matcher(sql).find()) {
            return null;
        }
        PlainSelect select;
        try {
            var statement = CCJSqlParserUtil.parse(sql, parser -> parser.withTimeOut(300));
            if (!(statement instanceof PlainSelect plain) || plain.getJoins() == null
                    || !(plain.getFromItem() instanceof Table main)) {
                return null;
            }
            select = plain;
            var measure = ALIASED_MEASURE.matcher(plain.getSelectItems().toString());
            if (!measure.find()) {
                return null;
            }
            String measureAlias = measure.group(2);
            List<Table> sources = new ArrayList<>();
            sources.add(main);
            plain.getJoins().forEach(join -> {
                if (join.getRightItem() instanceof Table table) {
                    sources.add(table);
                }
            });
            for (Table parent : sources) {
                for (Table child : sources) {
                    if (child == parent || alias(child).equalsIgnoreCase(measureAlias)
                            || !isNonUniqueChildJoin(schema, select.getJoins(), child, parent)) {
                        continue;
                    }
                    boolean repeatsMeasure = alias(parent).equalsIgnoreCase(measureAlias)
                            || sources.stream().filter(t -> alias(t).equalsIgnoreCase(measureAlias))
                            .anyMatch(t -> isNonUniqueChildJoin(schema, select.getJoins(), t, parent));
                    if (repeatsMeasure) {
                        return "The join to " + child.getName() + " may repeat rows counted by " + measureAlias + ".";
                    }
                }
            }
        } catch (Exception ignored) {
            // The advisory parser may not support a query which the database can execute.
        }
        return null;
    }

    static boolean isNonUniqueChildJoin(Mschema schema, List<Join> joins, Table child, Table parent) {
        var table = schema.tables().entrySet().stream()
                .filter(e -> key(e.getKey()).equals(key(child.getName()))).findFirst().orElse(null);
        if (table == null) {
            return false;
        }
        var keys = schema.foreignKeys().stream().filter(fk -> key(fk.table()).equals(key(child.getName()))
                && key(fk.refTable()).equals(key(parent.getName())))
                .filter(fk -> joins.stream().flatMap(join -> join.getOnExpressions().stream())
                        .anyMatch(on -> hasEquality(on, child, parent, fk))).toList();
        if (keys.isEmpty()) {
            return false;
        }
        var primaryKey = table.getValue().fields().entrySet().stream().filter(e -> e.getValue().primaryKey())
                .map(e -> key(e.getKey())).toList();
        return primaryKey.isEmpty() || !keys.stream().map(fk -> key(fk.column())).toList().containsAll(primaryKey);
    }

    private static boolean hasEquality(Expression expression, Table child, Table parent, Mschema.FkDef fk) {
        if (expression instanceof AndExpression and) {
            return hasEquality(and.getLeftExpression(), child, parent, fk)
                    || hasEquality(and.getRightExpression(), child, parent, fk);
        }
        if (expression instanceof EqualsTo equals && equals.getLeftExpression() instanceof Column left
                && equals.getRightExpression() instanceof Column right) {
            return (isColumn(left, child, fk.column()) && isColumn(right, parent, fk.refColumn()))
                    || (isColumn(right, child, fk.column()) && isColumn(left, parent, fk.refColumn()));
        }
        return false;
    }

    private static boolean isColumn(Column column, Table table, String name) {
        return column.getTable() != null && key(column.getTable().getName()).equals(key(alias(table)))
                && key(column.getColumnName()).equals(key(name));
    }

    static String alias(Table table) {
        return table.getAlias() == null ? table.getName() : table.getAlias().getName();
    }

    static String key(String name) {
        return name.replaceAll("[`\"\\[\\]]", "").toLowerCase(Locale.ROOT);
    }

    private static String aliasKey(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String oneLine(String detail) {
        if (detail == null || detail.isBlank()) {
            return "The database rejected the query.";
        }
        String line = detail.lines().findFirst().orElse("");
        return line.substring(0, Math.min(500, line.length()));
    }

    private static SqlDiagnostic error(String rule, String message, String fix) {
        return new SqlDiagnostic(rule, Severity.ERROR, message, fix);
    }

    private static SqlDiagnostic warning(String rule, String message, String fix) {
        return new SqlDiagnostic(rule, Severity.WARNING, message, fix);
    }
}
