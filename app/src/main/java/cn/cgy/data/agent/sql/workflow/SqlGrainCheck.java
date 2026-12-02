package cn.cgy.data.agent.sql.workflow;

import cn.cgy.data.agent.sql.schema.Mschema;
import cn.cgy.data.agent.sql.schema.SqlCatalog;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.AllColumns;
import net.sf.jsqlparser.statement.select.Join;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SetOperationList;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static cn.cgy.data.agent.sql.workflow.SqlChecks.alias;
import static cn.cgy.data.agent.sql.workflow.SqlChecks.key;

/** Looks for a specific disagreement between the question's counting unit and the SQL grain. */
final class SqlGrainCheck {
    private static final Pattern ITEM = Pattern.compile("\\bitems?\\b");
    private static final Pattern RECORD = Pattern.compile("\\brecords?\\b");
    private static final Pattern LIST_SAMPLE = Pattern.compile("[^,]+, *[^,]+(?:, *[^,]+)*");

    private SqlGrainCheck() { }

    static Evidence detect(String question, String evidence, String sql, SqlCatalog catalog) {
        if (!sql.toUpperCase(java.util.Locale.ROOT).contains("COUNT")) return null;
        String words = SqlCatalog.normalize(question);
        String context = SqlCatalog.normalize(evidence);
        boolean asksForItemsPerRecord = mentionsItem(words) && (mentionsRecord(words)
                || mentionsItem(context) && mentionsRecord(context));
        for (PlainSelect query : selects(sql)) {
            if (query.getGroupBy() == null) {
                continue;
            }
            var tables = tables(query);
            var aggregates = counts(query);
            if (aggregates.size() != 1 || !countsRows(aggregates.getFirst(), tables, catalog)) {
                continue;
            }
            for (Table table : tables) {
                var def = tableDef(catalog, table);
                String id = singlePrimaryKey(def);
                if (id == null) {
                    continue;
                }
                String name = key(table.getName());
                if (asksToCount(words, name) && query.getJoins() != null && tables.stream().anyMatch(child ->
                        child != table && SqlChecks.isNonUniqueChildJoin(catalog.schema(), query.getJoins(), child, table))) {
                    return new Evidence("ENTITY_GRAIN", name, id, null);
                }
                if (!asksForItemsPerRecord) {
                    continue;
                }
                for (Object expression : query.getGroupBy().getGroupByExpressions()) {
                    if (expression instanceof Column column && belongsTo(column, table, tables)
                            && hasListSamples(catalog, name, key(column.getColumnName()))) {
                        return new Evidence("LIST_GRAIN", name, id, key(column.getColumnName()));
                    }
                }
            }
        }
        return null;
    }

    private static boolean mentionsItem(String text) {
        return ITEM.matcher(text).find() || text.contains("商品");
    }

    private static boolean mentionsRecord(String text) {
        return RECORD.matcher(text).find() || text.contains("记录");
    }

    private static boolean asksToCount(String question, String table) {
        String entity = Pattern.quote(SqlCatalog.normalize(table));
        return Pattern.compile("\\b(?:most|many|number of|count(?: of)?|distinct|different) " + entity + "(?:s|es)?\\b")
                .matcher(question).find();
    }

    private static Mschema.TableDef tableDef(SqlCatalog catalog, Table table) {
        return catalog.schema().tables().entrySet().stream().filter(e -> key(e.getKey()).equals(key(table.getName())))
                .map(java.util.Map.Entry::getValue).findFirst().orElse(null);
    }

    private static String singlePrimaryKey(Mschema.TableDef def) {
        if (def == null) return null;
        var keys = def.fields().entrySet().stream().filter(e -> e.getValue().primaryKey()).toList();
        return keys.size() == 1 ? key(keys.getFirst().getKey()) : null;
    }

    private static boolean hasListSamples(SqlCatalog catalog, String table, String column) {
        return catalog.profiles().entrySet().stream()
                .filter(e -> key(e.getKey().table()).equals(table) && key(e.getKey().name()).equals(column))
                .flatMap(e -> e.getValue().textValues().stream()).distinct()
                .filter(value -> LIST_SAMPLE.matcher(value).matches()).limit(2).count() == 2;
    }

    private static List<Function> counts(PlainSelect query) {
        return query.getSelectItems().stream().map(item -> item.getExpression())
                .filter(Function.class::isInstance).map(Function.class::cast)
                .filter(f -> "COUNT".equalsIgnoreCase(f.getName())).toList();
    }

    private static boolean countsRows(Function count, List<Table> tables, SqlCatalog catalog) {
        if (count.isDistinct()) return false;
        if (count.isAllColumns()) return true;
        if (count.getParameters() == null || count.getParameters().size() != 1) return false;
        var argument = count.getParameters().getFirst();
        if (argument instanceof AllColumns || "1".equals(argument.toString())) return true;
        if (!(argument instanceof Column column)) return false;
        var matches = new ArrayList<Mschema.FieldDef>();
        for (Table table : tables) {
            if (qualifier(column) != null && !belongsTo(column, table, tables)) continue;
            var def = tableDef(catalog, table);
            if (def != null) {
                def.fields().forEach((name, field) -> {
                    if (key(name).equals(key(column.getColumnName()))) matches.add(field);
                });
            }
        }
        return matches.size() == 1 && (matches.getFirst().primaryKey() || !matches.getFirst().nullable());
    }

    private static List<Table> tables(PlainSelect query) {
        List<Table> tables = new ArrayList<>();
        if (query.getFromItem() instanceof Table table) tables.add(table);
        if (query.getJoins() != null) {
            for (Join join : query.getJoins()) {
                if (join.getRightItem() instanceof Table table) tables.add(table);
            }
        }
        return tables;
    }

    private static boolean belongsTo(Column column, Table table, List<Table> tables) {
        String qualifier = qualifier(column);
        return qualifier == null ? tables.size() == 1 : key(alias(table)).equals(key(qualifier));
    }

    private static String qualifier(Column column) {
        return column.getTable() == null ? null : column.getTable().getName();
    }

    private static List<PlainSelect> selects(String sql) {
        List<PlainSelect> queries = new ArrayList<>();
        try {
            if (CCJSqlParserUtil.parse(sql, p -> p.withTimeOut(300)) instanceof Select select) collect(select, queries);
        } catch (Exception ignored) {
            // A supported database query may use syntax the advisory parser does not understand.
        }
        return queries;
    }

    private static void collect(Select select, List<PlainSelect> queries) {
        if (select.getWithItemsList() != null) {
            select.getWithItemsList().forEach(item -> collect(item.getSelect(), queries));
        }
        if (select instanceof ParenthesedSelect subquery) collect(subquery.getSelect(), queries);
        if (select instanceof SetOperationList set) set.getSelects().forEach(item -> collect(item, queries));
        if (select instanceof PlainSelect plain) {
            queries.add(plain);
            if (plain.getFromItem() instanceof ParenthesedSelect nested) collect(nested, queries);
        }
    }

    record Evidence(String rule, String table, String primaryKey, String listColumn) {
        String requirement() {
            String id = table + "." + primaryKey;
            return listColumn == null
                    ? "Count distinct entities by " + id + " after the join instead of counting joined rows."
                    : "Samples of " + table + "." + listColumn + " contain multiple comma-separated items. "
                    + "If the question asks for individual items, split and trim them and count distinct records by " + id + ".";
        }

        boolean supports(String sql) {
            if (listColumn != null) {
                // Require visible use of the source field and evidence of splitting before trusting a derived key.
                String lower = sql.toLowerCase(java.util.Locale.ROOT);
                if (!lower.contains(listColumn) || !lower.matches("(?s).*\\b(?:json_each|json_table|split|unnest|instr)\\s*\\(.*")) {
                    return false;
                }
            }
            for (PlainSelect query : selects(sql)) {
                List<Table> tables = tables(query);
                for (Function f : counts(query)) {
                    if (f.isDistinct() && f.getParameters() != null && f.getParameters().size() == 1
                            && f.getParameters().getFirst() instanceof Column column && key(column.getColumnName()).equals(primaryKey)
                            && (listColumn != null || tables.stream().anyMatch(t -> key(t.getName()).equals(table)
                            && belongsTo(column, t, tables)))) {
                        return true;
                    }
                }
            }
            return false;
        }

        boolean sameSourceConditions(String primary, String alternate) {
            return sourceConditions(primary).equals(sourceConditions(alternate));
        }

        private List<Conditions> sourceConditions(String sql) {
            return selects(sql).stream().filter(q -> tables(q).stream().anyMatch(t -> key(t.getName()).equals(table)))
                    .map(q -> new Conditions(tables(q).stream().map(t -> key(t.getName())).toList(),
                            q.getJoins() == null ? List.of() : q.getJoins().stream().map(Join::toString).toList(),
                            q.getWhere() == null ? "" : q.getWhere().toString())).toList();
        }
    }

    private record Conditions(List<String> tables, List<String> joins, String filter) { }
}
