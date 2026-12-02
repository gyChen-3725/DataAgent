package cn.cgy.data.agent.service;

import cn.cgy.data.agent.domain.entities.LookupResult;
import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.FkDesc;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.GlossaryDesc;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.Root;
import cn.cgy.data.agent.domain.entities.SchemaCatalog.TableDesc;
import cn.cgy.data.agent.domain.entities.TableEntry;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * schema 字典加载服务
 */
@Slf4j
@Service
public class SchemaCatalogService {

    /**
     * schema 字典在 classpath 下的路径。切换业务库时只改配置，不改代码。
     */
    @Value("${data-agent.schema.file:schema/data_agent-olist.yml}")
    private String schemaFile;
    @Value("${data-agent.schema.provider:mschema}")
    private String schemaProvider;

    @Autowired
    private MschemaCacheService introspection;

    private volatile State state;

    @PostConstruct
    public void load() {
        long t0 = System.currentTimeMillis();
        try (InputStream in = new ClassPathResource(schemaFile).getInputStream()) {
            ObjectMapper mapper = new ObjectMapper(new YAMLFactory());
            byte[] yaml = in.readAllBytes();
            Root catalog = mapper.readValue(yaml, Root.class);
            String revision = HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(yaml), 0, 8);
            state = new State(catalog, toSqlCatalog(catalog, revision));
            log.info("[DataAgent] schema 字典加载完成：{} 表 + {} 视图 + {} 术语，耗时 {}ms",
                    catalog.tables().size(), catalog.views().size(), catalog.glossary().size(),
                    System.currentTimeMillis() - t0);
        } catch (Exception e) {
            if (state != null) {
                log.warn("[DataAgent] keeping current schema snapshot after refresh failure", e);
                return;
            }
            throw new IllegalStateException(
                    "加载 schema/glossary 字典失败：" + schemaFile + "，data 工具将无法工作", e);
        }
    }

    /**
     * 列出全部表和视图（含描述 + 关联表）。
     */
    public List<TableEntry> listAll() {
        Root catalog = state.root();
        List<TableEntry> out = new ArrayList<>();
        catalog.tables().forEach((name, desc) ->
                out.add(new TableEntry(name, desc, false, relatedTablesOf(desc))));
        catalog.views().forEach((name, desc) ->
                out.add(new TableEntry(name, desc, true, relatedTablesOf(desc))));
        return out;
    }

    /**
     * 按表名查详情；先查 tables 再查 views，找不到返回 null。
     */
    public TableEntry find(String name) {
        if (name == null) {
            return null;
        }
        String trimmed = name.trim();
        Root catalog = state.root();
        TableDesc t = catalog.tables().get(trimmed);
        if (t != null) {
            return new TableEntry(trimmed, t, false, relatedTablesOf(t));
        }
        TableDesc v = catalog.views().get(trimmed);
        if (v != null) {
            return new TableEntry(trimmed, v, true, relatedTablesOf(v));
        }
        return null;
    }

    /**
     * 批量查详情；未找到的表名出现在 TableEntry#missing() 里供调用方提示 LLM。
     */
    public LookupResult findMany(List<String> names) {
        if (names == null || names.isEmpty()) {
            return new LookupResult(List.of(), List.of());
        }
        List<TableEntry> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String n : names) {
            String trimmed = n == null ? "" : n.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            TableEntry e = find(trimmed);
            if (e != null) {
                found.add(e);
            } else {
                missing.add(trimmed);
            }
        }
        return new LookupResult(found, missing);
    }

    /**
     * 该表的外键目标表名（去重 + 排序）。
     */
    private List<String> relatedTablesOf(TableDesc desc) {
        if (desc == null || desc.foreignKeys().isEmpty()) {
            return Collections.emptyList();
        }
        return desc.foreignKeys().stream()
                .map(FkDesc::refTable)
                .filter(s -> s != null && !s.isEmpty())
                .distinct()
                .sorted()
                .toList();
    }

    /**
     * 全部业务术语（按 YAML 配置顺序），供 LookupGlossaryTool 拼进 tool description。
     */
    public List<GlossaryDesc> glossary() {
        return state.root().glossary();
    }

    public SqlCatalog snapshot() {
        SqlCatalog yaml = state.snapshot();
        if (!"mschema".equalsIgnoreCase(schemaProvider) || introspection == null) {
            return yaml;
        }
        try {
            return mergeIntrospection(yaml, introspection.get());
        } catch (RuntimeException failure) {
            log.debug("[DataAgent] using YAML metadata after introspection unavailable", failure);
            return yaml;
        }
    }

    private SqlCatalog mergeIntrospection(SqlCatalog yaml, Mschema physical) {
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        yaml.schema().tables().forEach((name, defined) -> {
            Mschema.TableDef actual = physical.tables().get(name);
            if (actual == null) {
                return;
            }
            Map<String, Mschema.FieldDef> fields = new LinkedHashMap<>();
            defined.fields().forEach((column, declared) -> {
                Mschema.FieldDef observed = actual.fields().get(column);
                if (observed != null) {
                    fields.put(column, new Mschema.FieldDef(observed.type(), observed.primaryKey(), observed.nullable(),
                            declared.comment() == null ? observed.comment() : declared.comment(), List.of()));
                }
            });
            if (!fields.isEmpty()) {
                tables.put(name, new Mschema.TableDef(defined.comment(), fields));
            }
        });
        if (tables.isEmpty()) {
            return yaml;
        }
        var keys = new java.util.LinkedHashSet<Mschema.FkDef>();
        keys.addAll(physical.foreignKeys());
        keys.addAll(yaml.schema().foreignKeys());
        var visibleKeys = keys.stream().filter(key -> hasField(tables, key.table(), key.column())
                && hasField(tables, key.refTable(), key.refColumn())).toList();
        var aliases = new LinkedHashMap<SqlCatalog.Column, Map<String, List<String>>>();
        yaml.valueAliases().forEach((col, values) -> {
            if (hasField(tables, col.table(), col.name())) {
                aliases.put(col, values);
            }
        });
        var schema = new Mschema(physical.dbId(), tables, visibleKeys);
        String revision = yaml.revision() + "-" + Integer.toUnsignedString(schema.hashCode(), 16);
        return new SqlCatalog(revision, "business YAML and JDBC schema", schema, yaml.glossary(), Map.of(), aliases);
    }

    private static boolean hasField(Map<String, Mschema.TableDef> tables, String table, String field) {
        return tables.containsKey(table) && tables.get(table).fields().containsKey(field);
    }

    private SqlCatalog toSqlCatalog(Root root, String revision) {
        Map<String, TableDesc> entries = new LinkedHashMap<>(root.tables());
        entries.putAll(root.views());
        Map<String, Mschema.TableDef> tables = new LinkedHashMap<>();
        List<Mschema.FkDef> keys = new ArrayList<>();
        Map<SqlCatalog.Column, Map<String, List<String>>> aliases = new LinkedHashMap<>();
        entries.forEach((table, desc) -> {
            Map<String, Mschema.FieldDef> fields = new LinkedHashMap<>();
            desc.columns().forEach((name, col) -> {
                fields.put(name, new Mschema.FieldDef(col.type(), "PRI".equalsIgnoreCase(col.key()),
                        col.isNullable(), col.comment(), List.of()));
                if (!col.valueAliases().isEmpty()) {
                    Map<String, List<String>> values = new LinkedHashMap<>();
                    col.valueAliases().forEach((value, names) -> values.put(value, List.copyOf(names)));
                    aliases.put(new SqlCatalog.Column(table, name), Collections.unmodifiableMap(values));
                }
            });
            tables.put(table, new Mschema.TableDef(desc.description(), fields));
            desc.foreignKeys().forEach(key -> keys.add(new Mschema.FkDef(table, key.column(), key.refTable(),
                    key.refColumn(), key.constraint(), key.position())));
        });
        return new SqlCatalog(revision, "business YAML", new Mschema("business", tables, keys),
                root.glossary(), Map.of(), aliases);
    }

    private record State(Root root, SqlCatalog snapshot) { }
}
