package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.GlossaryDesc;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** A single version of schema, business definitions and data-derived metadata. */
public record SqlCatalog(String revision, String source, Mschema schema, List<GlossaryDesc> glossary,
                         Map<Column, ColumnProfile> profiles, Map<Column, Map<String, List<String>>> valueAliases,
                         Map<String, List<ValueMatch>> valueIndex) {
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern CJK_BOUNDARY = Pattern.compile(
            "(?<=\\p{IsHan})(?=[\\p{IsLatin}\\p{N}])|(?<=[\\p{IsLatin}\\p{N}])(?=\\p{IsHan})");

    public SqlCatalog(String revision, String source, Mschema schema, List<GlossaryDesc> glossary,
                      Map<Column, ColumnProfile> profiles, Map<Column, Map<String, List<String>>> valueAliases) {
        this(revision, source, immutableSchema(schema), List.copyOf(glossary), Map.copyOf(profiles),
                Map.copyOf(valueAliases), index(profiles));
    }

    private static Mschema immutableSchema(Mschema schema) {
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        schema.tables().forEach((name, table) -> {
            Map<String, Mschema.FieldDef> fields = new LinkedHashMap<>();
            table.fields().forEach((key, field) -> fields.put(key, new Mschema.FieldDef(
                    field.type(), field.primaryKey(), field.nullable(), field.comment(), List.copyOf(field.examples()))));
            tables.put(name, new Mschema.TableDef(table.comment(), Collections.unmodifiableMap(fields)));
        });
        return new Mschema(schema.dbId(), Collections.unmodifiableMap(tables), List.copyOf(schema.foreignKeys()));
    }

    private static Map<String, List<ValueMatch>> index(Map<Column, ColumnProfile> profiles) {
        Map<String, List<ValueMatch>> index = new LinkedHashMap<>();
        profiles.forEach((column, profile) -> profile.textValues().forEach(value -> {
            String key = normalize(value);
            if (key.length() >= 2 && key.length() <= 100) {
                index.computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(new ValueMatch(column, value, "SQLite bounded sample"));
            }
        }));
        index.replaceAll((key, matches) -> List.copyOf(matches));
        return Map.copyOf(index);
    }

    public static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String folded = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return SEPARATORS.matcher(CJK_BOUNDARY.matcher(folded).replaceAll(" ")).replaceAll(" ").strip();
    }

    public record Column(String table, String name) { }

    public record ColumnProfile(int sampledRows, int nulls, int distinctTextValues,
                                String dateShape, List<String> textValues) {
        public ColumnProfile {
            textValues = List.copyOf(textValues);
        }
    }

    public record ValueMatch(Column column, String value, String source) { }
}
