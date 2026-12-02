package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.GlossaryDesc;
import cn.cgy.data.agent.service.SqlCatalog.Column;
import cn.cgy.data.agent.service.SqlCatalog.ValueMatch;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Deterministic linking with a full-schema fallback for ambiguous requests. */
public final class SchemaLinker {
    private static final int SEED_LIMIT = 4;
    private static final int VALUE_LIMIT = 12;
    private static final int BUSINESS_PROBE_LIMIT = 2;
    private static final Pattern IDENTIFIER_WORDS = Pattern.compile(
            "(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])");
    private static final Set<String> GENERIC_KEY_WORDS = Set.of("user", "users", "key", "keys", "ref", "reference");
    private static final Set<String> COMMON = Set.of("the", "and", "for", "with", "what", "from", "that",
            "list", "each", "which", "give", "were", "are", "was", "have", "has", "all", "value", "name",
            "number", "table", "column", "count", "show", "total", "data", "code", "type", "in", "as", "to",
            "of", "by", "on", "is", "at", "or", "an");

    private SchemaLinker() { }

    public static Context link(SqlCatalog catalog, String query, ValueLookup lookup) {
        String text = SqlCatalog.normalize(query);
        List<GlossaryDesc> glossary = catalog.glossary().stream().filter(term ->
                matches(text, SqlCatalog.normalize(term.term())) || term.synonyms().stream()
                        .anyMatch(alias -> matches(text, SqlCatalog.normalize(alias)))).toList();
        List<ValueMatch> values = new ArrayList<>(indexedMatches(catalog, text));
        values.addAll(authorizedMatches(catalog, text, lookup));
        Map<String, Integer> scores = new LinkedHashMap<>();
        Set<String> anchors = new LinkedHashSet<>();
        Set<String> queryWords = words(text);
        catalog.schema().tables().forEach((table, def) -> {
            int score = Math.min(4, overlap(queryWords, def.comment()));
            String tableName = identifierText(table);
            String singular = singularTableName(tableName);
            if ((!COMMON.contains(tableName) && matches(text, tableName))
                    || (!singular.equals(tableName) && !COMMON.contains(singular) && matches(text, singular))) {
                anchors.add(table);
                score += 10;
            }
            for (var field : def.fields().entrySet()) {
                String name = SqlCatalog.normalize(field.getKey());
                if (name.length() >= 4 && !COMMON.contains(name) && matches(text, name)) {
                    score += 4;
                } else if (!COMMON.contains(name)) {
                    score += Math.min(2, overlap(queryWords, field.getKey()));
                }
            }
            if (glossary.stream().anyMatch(term ->
                    matches(SqlCatalog.normalize(term.sqlFragment()), SqlCatalog.normalize(table)))) {
                anchors.add(table);
                score += 10;
            }
            if (values.stream().anyMatch(match -> match.column().table().equals(table))) {
                anchors.add(table);
                score += 8;
            }
            scores.put(table, score);
        });

        List<RelationMatch> relations = matchRelations(catalog.schema(), anchors, text, queryWords);
        relations.forEach(match -> anchors.add(match.keys().getFirst().refTable()));
        Set<String> selected = new LinkedHashSet<>();
        if (scores.size() <= SEED_LIMIT || anchors.isEmpty() || anchors.size() > SEED_LIMIT) {
            selected.addAll(scores.keySet());
        } else {
            selected.addAll(anchors);
            scores.entrySet().stream().filter(e -> e.getValue() >= 3 && !selected.contains(e.getKey()))
                    .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .limit(SEED_LIMIT - selected.size()).map(Map.Entry::getKey).toList().forEach(selected::add);
            completePaths(catalog.schema(), selected);
        }
        return context(catalog, selected, glossary, values, scores, relations);
    }

    public static Context expand(SqlCatalog catalog, Context current, Set<String> referencedTables) {
        Set<String> selected = new LinkedHashSet<>(current.schema().tables().keySet());
        for (String table : catalog.schema().tables().keySet()) {
            if (referencedTables.stream().anyMatch(table::equalsIgnoreCase)) {
                selected.add(table);
            }
        }
        if (selected.size() == current.schema().tables().size()) {
            return current;
        }
        completePaths(catalog.schema(), selected);
        return context(catalog, selected, current.glossary(), current.values(), current.tableScores(),
                current.relations());
    }

    private static Context context(SqlCatalog catalog, Set<String> selected, List<GlossaryDesc> glossary,
                                   List<ValueMatch> values, Map<String, Integer> scores, List<RelationMatch> relations) {
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        catalog.schema().tables().forEach((name, def) -> {
            if (selected.contains(name)) {
                tables.put(name, def);
            }
        });
        var keys = catalog.schema().foreignKeys().stream()
                .filter(key -> selected.contains(key.table()) && selected.contains(key.refTable())).toList();
        var descriptions = new LinkedHashMap<Column, SqlCatalog.ColumnProfile>();
        catalog.profiles().forEach((col, profile) -> {
            if (selected.contains(col.table())) {
                descriptions.put(col, profile);
            }
        });
        return new Context(new Mschema(catalog.schema().dbId(), tables, keys), glossary,
                values.stream().filter(match -> selected.contains(match.column().table())).toList(),
                Map.copyOf(descriptions), Map.copyOf(scores), relations);
    }

    /**
     * Follow declared relationships from tables already grounded by the question.
     * A requested target attribute and a source key's role must both match.
     */
    private static List<RelationMatch> matchRelations(Mschema schema, Set<String> anchors,
                                                      String text, Set<String> queryWords) {
        Map<List<String>, List<Mschema.FkDef>> groups = new LinkedHashMap<>();
        for (var key : schema.foreignKeys()) {
            if (!anchors.contains(key.table()) || key.table().equals(key.refTable())
                    || !schema.tables().containsKey(key.refTable())) {
                continue;
            }
            List<String> groupId = key.constraint() == null
                    ? List.of(key.table(), key.refTable(), key.column(), key.refColumn())
                    : List.of(key.table(), key.refTable(), key.constraint());
            groups.computeIfAbsent(groupId, ignored -> new ArrayList<>()).add(key);
        }
        List<RelationMatch> matches = new ArrayList<>();
        for (var group : groups.values()) {
            boolean roleMatch = group.stream().flatMap(key -> words(identifierText(key.column())).stream())
                    .filter(word -> !GENERIC_KEY_WORDS.contains(word)).anyMatch(queryWords::contains);
            if (!roleMatch) {
                continue;
            }
            var target = schema.tables().get(group.getFirst().refTable());
            List<String> fields = target.fields().keySet().stream()
                    .filter(column -> !words(identifierText(column)).isEmpty())
                    .filter(column -> matches(text, identifierText(column))).limit(4).toList();
            if (!fields.isEmpty()) {
                matches.add(new RelationMatch(group.stream().sorted(Comparator.comparingInt(Mschema.FkDef::position))
                        .toList(), fields));
            }
        }
        return List.copyOf(matches);
    }

    private static String identifierText(String identifier) {
        return SqlCatalog.normalize(IDENTIFIER_WORDS.matcher(identifier).replaceAll(" "));
    }

    private static String singularTableName(String name) {
        if (name.length() < 5) {
            return name;
        }
        if (name.endsWith("ies")) {
            return name.substring(0, name.length() - 3) + "y";
        }
        if (name.endsWith("sses") || name.endsWith("shes") || name.endsWith("ches")) {
            return name.substring(0, name.length() - 2);
        }
        if (name.endsWith("s") && !name.endsWith("ss") && !name.endsWith("us") && !name.endsWith("is")) {
            return name.substring(0, name.length() - 1);
        }
        return name;
    }

    private static List<ValueMatch> indexedMatches(SqlCatalog catalog, String text) {
        String[] tokens = text.split(" ");
        Set<ValueMatch> results = new LinkedHashSet<>();
        for (int width = Math.min(8, tokens.length); width > 0 && results.size() < VALUE_LIMIT; width--) {
            for (int start = 0; start + width <= tokens.length && results.size() < VALUE_LIMIT; start++) {
                String phrase = String.join(" ", java.util.Arrays.copyOfRange(tokens, start, start + width));
                if (COMMON.contains(phrase) || phrase.length() < 2
                        || (phrase.length() < 5 && phrase.chars().allMatch(Character::isDigit))) {
                    continue;
                }
                List<ValueMatch> options = catalog.valueIndex().getOrDefault(phrase, List.of());
                // A value occurring in many fields does not identify any one of them.
                if (options.size() <= 4) {
                    options.stream().limit(VALUE_LIMIT - results.size()).forEach(results::add);
                }
            }
        }
        return List.copyOf(results);
    }

    private static List<ValueMatch> authorizedMatches(SqlCatalog catalog, String text, ValueLookup lookup) {
        List<ValueMatch> matches = new ArrayList<>();
        int probes = 0;
        var aliases = catalog.valueAliases().entrySet().stream()
                .sorted(Comparator.comparing(e -> e.getKey().table() + "." + e.getKey().name())).toList();
        for (var field : aliases) {
            if (probes >= BUSINESS_PROBE_LIMIT) {
                break;
            }
            List<String> candidates = field.getValue().entrySet().stream().filter(value ->
                    matches(text, SqlCatalog.normalize(value.getKey())) || value.getValue().stream()
                            .anyMatch(alias -> matches(text, SqlCatalog.normalize(alias))))
                    .map(Map.Entry::getKey).sorted().limit(6).toList();
            if (!candidates.isEmpty()) {
                probes++;
                for (String actual : lookup.visibleValues(field.getKey(), candidates)) {
                    if (candidates.stream().anyMatch(value -> SqlCatalog.normalize(value).equals(SqlCatalog.normalize(actual)))) {
                        matches.add(new ValueMatch(field.getKey(), actual, "authorized database match"));
                    }
                }
            }
        }
        return matches;
    }

    private static boolean matches(String text, String phrase) {
        if (phrase.isBlank()) {
            return false;
        }
        boolean ideographic = phrase.codePoints().anyMatch(Character::isIdeographic);
        return ideographic ? text.contains(phrase) : (" " + text + " ").contains(" " + phrase + " ");
    }

    private static Set<String> words(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String word : SqlCatalog.normalize(text).split(" ")) {
            if (word.length() >= 3 && !COMMON.contains(word)) {
                words.add(word);
            }
        }
        return words;
    }

    private static int overlap(Set<String> query, String text) {
        return (int) words(text).stream().filter(query::contains).count();
    }

    private static void completePaths(Mschema schema, Set<String> selected) {
        Map<String, Set<String>> graph = new LinkedHashMap<>();
        for (var key : schema.foreignKeys()) {
            if (schema.tables().containsKey(key.table()) && schema.tables().containsKey(key.refTable())) {
                graph.computeIfAbsent(key.table(), ignored -> new LinkedHashSet<>()).add(key.refTable());
                graph.computeIfAbsent(key.refTable(), ignored -> new LinkedHashSet<>()).add(key.table());
            }
        }
        List<String> seeds = List.copyOf(selected);
        for (int from = 0; from < seeds.size(); from++) {
            for (int to = from + 1; to < seeds.size(); to++) {
                selected.addAll(shortestPath(graph, seeds.get(from), seeds.get(to)));
            }
        }
    }

    private static List<String> shortestPath(Map<String, Set<String>> graph, String from, String to) {
        ArrayDeque<String> queue = new ArrayDeque<>();
        Map<String, String> parents = new HashMap<>();
        queue.add(from);
        parents.put(from, null);
        while (!queue.isEmpty() && !parents.containsKey(to)) {
            String next = queue.remove();
            for (String neighbor : graph.getOrDefault(next, Set.of())) {
                if (!parents.containsKey(neighbor)) {
                    parents.put(neighbor, next);
                    queue.add(neighbor);
                }
            }
        }
        List<String> path = new ArrayList<>();
        for (String current = parents.get(to); current != null && !current.equals(from); current = parents.get(current)) {
            path.add(current);
        }
        return path;
    }

    public record Context(Mschema schema, List<GlossaryDesc> glossary, List<ValueMatch> values,
                          Map<Column, SqlCatalog.ColumnProfile> profiles, Map<String, Integer> tableScores,
                          List<RelationMatch> relations) { }

    public record RelationMatch(List<Mschema.FkDef> keys, List<String> targetFields) { }

    @FunctionalInterface
    public interface ValueLookup {
        List<String> visibleValues(Column field, List<String> candidates);
    }
}
