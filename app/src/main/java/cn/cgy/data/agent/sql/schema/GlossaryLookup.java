package cn.cgy.data.agent.sql.schema;

import cn.cgy.data.agent.sql.schema.SchemaCatalog.GlossaryDesc;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Exact catalog lookup, with canonical names taking precedence over synonyms. */
public final class GlossaryLookup {
    private final Map<String, GlossaryDesc> names = new HashMap<>();
    private final Map<String, GlossaryDesc> synonyms = new HashMap<>();

    public GlossaryLookup(List<GlossaryDesc> terms) {
        for (GlossaryDesc entry : terms) {
            if (entry.term() != null && !entry.term().isBlank()) {
                names.put(normalize(entry.term()), entry);
            }
            for (String synonym : entry.synonyms()) {
                if (synonym != null && !synonym.isBlank()) {
                    synonyms.put(normalize(synonym), entry);
                }
            }
        }
    }

    public GlossaryDesc find(String term) {
        if (term == null) {
            return null;
        }
        String key = normalize(term);
        GlossaryDesc hit = names.get(key);
        return hit == null ? synonyms.get(key) : hit;
    }

    private static String normalize(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
