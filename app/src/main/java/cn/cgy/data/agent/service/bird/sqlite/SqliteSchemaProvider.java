package cn.cgy.data.agent.service.bird.sqlite;

import cn.cgy.data.agent.domain.entities.Mschema;
import cn.cgy.data.agent.domain.entities.Mschema.FieldDef;
import cn.cgy.data.agent.domain.entities.Mschema.FkDef;
import cn.cgy.data.agent.domain.entities.Mschema.TableDef;
import cn.cgy.data.agent.service.SchemaProvider;
import cn.cgy.data.agent.service.SqlCatalog;
import cn.cgy.data.agent.service.bird.sqlite.BirdDatabaseDescriptionLoader.ColumnDescription;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * SQLite schema 探查器（BIRD 评测用）。
 */
@Slf4j
public class SqliteSchemaProvider implements SchemaProvider {

    private static final String LIST_TABLES_SQL =
            "SELECT name, type FROM sqlite_master " +
                    "WHERE type IN ('table', 'view') AND name NOT LIKE 'sqlite_%' ORDER BY name";
    private static final int MAX_EXAMPLE_VALUES = 5;
    private static final int PROFILE_ROWS = 1024;
    private static final int MAX_CATALOGS = 16;
    private static final Map<Path, CachedCatalog> CATALOGS = new LinkedHashMap<>(16, 0.75f, true);

    private final String jdbcUrl;
    private final String sqlitePath;
    private final String dbId;
    private Map<String, Map<String, ColumnDescription>> descriptions;
    private Mschema schema;

    public SqliteSchemaProvider(String sqlitePath) {
        this.jdbcUrl = "jdbc:sqlite:" + sqlitePath;
        this.sqlitePath = sqlitePath;
        this.dbId = deriveDbId(sqlitePath);
    }

    @Override
    public String listTables() {
        Mschema current = schema();
        if (current.tables().isEmpty()) {
            return "Schema is empty. The SQLite file may contain no tables or the path may be wrong.";
        }
        return BirdMschemaFormatter.formatTableList(current);
    }

    @Override
    public String describeTables(List<String> tableNames) {
        if (tableNames == null || tableNames.isEmpty()) {
            return "tableNames is empty. Provide exact table names, or call listTables first.";
        }

        Mschema current = schema();
        List<String> found = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String name : tableNames) {
            String trimmed = name == null ? "" : name.trim();
            if (current.tables().containsKey(trimmed)) {
                found.add(trimmed);
            } else if (!trimmed.isEmpty()) {
                missing.add(trimmed);
            }
        }

        if (found.isEmpty()) {
            return "No matching tables found: " + String.join(", ", missing)
                    + ". Call listTables and use exact table names.";
        }

        StringBuilder sb = new StringBuilder(BirdMschemaFormatter.formatTables(current, found));
        if (!missing.isEmpty()) {
            sb.append("\n\nMissing tables skipped: ").append(String.join(", ", missing))
                    .append(". Call listTables to verify exact names.");
        }
        return sb.toString().trim();
    }

    public String describeAllTables() {
        Mschema current = schema();
        if (current.tables().isEmpty()) {
            return "Schema is empty. The SQLite file may contain no tables or the path may be wrong.";
        }
        return BirdMschemaFormatter.formatTables(current, List.copyOf(current.tables().keySet()));
    }

    public Mschema schema() {
        if (schema == null) {
            schema = readSchema(true);
        }
        return schema;
    }

    /** Cache public benchmark metadata only. The cache is keyed by the canonical DB path. */
    public static synchronized SqlCatalog catalog(String sqlitePath) {
        Path path = Path.of(sqlitePath).toAbsolutePath().normalize();
        CachedCatalog previous = CATALOGS.get(path);
        try {
            String version = fingerprint(path);
            if (previous != null && previous.fingerprint().equals(version)) {
                return previous.snapshot();
            }
            var provider = new SqliteSchemaProvider(path.toString());
            Mschema schema = provider.readSchema(false);
            if (schema.tables().isEmpty()) {
                throw new IOException("Empty SQLite catalog");
            }
            Map<SqlCatalog.Column, SqlCatalog.ColumnProfile> profiles = provider.profile(schema);
            if (!version.equals(fingerprint(path))) {
                throw new IOException("SQLite catalog source changed during refresh");
            }
            String revision = java.util.UUID.nameUUIDFromBytes(version.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                    .toString();
            var result = new SqlCatalog(revision, "SQLite schema and BIRD field descriptions", schema,
                    List.of(), profiles, Map.of());
            CATALOGS.put(path, new CachedCatalog(version, result));
            if (CATALOGS.size() > MAX_CATALOGS) {
                CATALOGS.remove(CATALOGS.keySet().iterator().next());
            }
            return result;
        } catch (IOException | SQLException e) {
            log.warn("[bird-eval] catalog refresh failed | db={} reason={}", path.getFileName(), e.getClass().getSimpleName());
            if (previous != null) {
                return previous.snapshot();
            }
            throw new IllegalStateException("SQLite catalog unavailable", e);
        }
    }

    private static String fingerprint(Path path) throws IOException {
        StringBuilder version = new StringBuilder(fileVersion(path));
        Path wal = path.resolveSibling(path.getFileName() + "-wal");
        if (Files.exists(wal)) {
            version.append(';').append(fileVersion(wal));
        }
        Path descriptions = path.resolveSibling("database_description");
        if (Files.isDirectory(descriptions)) {
            try (var files = Files.list(descriptions)) {
                for (Path file : files.filter(p -> p.getFileName().toString().endsWith(".csv")).sorted().toList()) {
                    version.append(';').append(fileVersion(file));
                }
            }
        }
        return version.toString();
    }

    private static String fileVersion(Path path) throws IOException {
        var attrs = Files.readAttributes(path, BasicFileAttributes.class);
        return path + ":" + attrs.size() + ":" + attrs.lastModifiedTime();
    }

    private Mschema readSchema(boolean legacyExamples) {
        try (Connection conn = openReadOnly();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(LIST_TABLES_SQL)) {

            Map<String, TableDef> tables = new LinkedHashMap<>();
            while (rs.next()) {
                String tableName = rs.getString("name");
                tables.put(tableName, new TableDef("", new LinkedHashMap<>()));
            }

            for (String tableName : tables.keySet()) {
                Map<String, FieldDef> fields = tables.get(tableName).fields();
                for (ColumnDef c : readColumns(conn, tableName)) {
                    ColumnDescription desc = description(tableName, c.name);
                    fields.put(c.name, new FieldDef(
                            c.type,
                            c.pk,
                            !c.notNull,
                            desc.formattedComment(c.name),
                            legacyExamples ? fetchExamples(conn, tableName, c.name, c.type) : List.of()
                    ));
                }
            }

            List<FkDef> fks = new ArrayList<>();
            for (String tableName : tables.keySet()) {
                fks.addAll(readForeignKeys(conn, tableName));
            }
            return new Mschema(dbId, tables, fks);
        } catch (SQLException e) {
            log.warn("[bird-eval] sqlite schema 读取失败: {}", e.getMessage());
            return new Mschema(dbId, Map.of(), List.of());
        }
    }

    private List<ColumnDef> readColumns(Connection conn, String tableName) throws SQLException {
        List<ColumnDef> cols = new ArrayList<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + quoteIdent(tableName) + ")")) {
            while (rs.next()) {
                cols.add(new ColumnDef(
                        rs.getString("name"),
                        rs.getString("type"),
                        rs.getInt("notnull") == 1,
                        rs.getInt("pk") > 0));
            }
        }
        return cols;
    }

    private List<FkDef> readForeignKeys(Connection conn, String tableName) throws SQLException {
        List<FkDef> fks = new ArrayList<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA foreign_key_list(" + quoteIdent(tableName) + ")")) {
            // PRAGMA foreign_key_list 列顺序：id(1), seq(2), table(3), from(4), to(5), on_update(6), on_delete(7), match(8)
            // 不用列名取，"from"/"to" 在某些 sqlite-jdbc 版本里取不到
            while (rs.next()) {
                String refTable = rs.getString(3);
                String fromCol = rs.getString(4);
                String toCol = rs.getString(5);
                int position = rs.getInt(2);
                int constraint = rs.getInt(1);
                if (refTable == null || fromCol == null) {
                    continue;
                }
                // to 为 NULL 表示 FK 引用父表主键但未显式指定列名（SQLite 默认指向 PK）
                if (toCol == null) {
                    toCol = resolvePrimaryKeyColumn(conn, refTable, position);
                }
                if (toCol != null) {
                    fks.add(new FkDef(tableName, fromCol, refTable, toCol, Integer.toString(constraint), position));
                }
            }
        }
        return fks;
    }

    private static String resolvePrimaryKeyColumn(Connection conn, String tableName, int position) throws SQLException {
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("PRAGMA table_info(" + quoteIdent(tableName) + ")")) {
            while (rs.next()) {
                if (rs.getInt("pk") == position + 1) {
                    return rs.getString("name");
                }
            }
        }
        return null;
    }

    private Map<SqlCatalog.Column, SqlCatalog.ColumnProfile> profile(Mschema schema) throws SQLException {
        Map<SqlCatalog.Column, SqlCatalog.ColumnProfile> profiles = new LinkedHashMap<>();
        try (Connection connection = openReadOnly()) {
            for (var table : schema.tables().entrySet()) {
                var names = List.copyOf(table.getValue().fields().keySet());
                if (names.isEmpty()) {
                    continue;
                }
                List<Sample> samples = names.stream().map(name -> new Sample(table.getValue().fields().get(name).type()))
                        .toList();
                String columns = names.stream().map(SqliteSchemaProvider::quoteIdent).collect(Collectors.joining(", "));
                String sql = "SELECT " + columns + " FROM " + quoteIdent(table.getKey()) + " LIMIT " + PROFILE_ROWS;
                int rows = 0;
                try (Statement stmt = connection.createStatement()) {
                    stmt.setQueryTimeout(5);
                    try (ResultSet rs = stmt.executeQuery(sql)) {
                        while (rs.next()) {
                            rows++;
                            for (int index = 0; index < samples.size(); index++) {
                                samples.get(index).observe(rs.getObject(index + 1));
                            }
                        }
                    }
                } catch (SQLException e) {
                    log.debug("[bird-eval] table profile unavailable | table={}", table.getKey());
                    continue;
                }
                for (int index = 0; index < samples.size(); index++) {
                    profiles.put(new SqlCatalog.Column(table.getKey(), names.get(index)), samples.get(index).profile(rows));
                }
            }
        }
        return profiles;
    }

    private static final class Sample {
        private final boolean text;
        private int nulls;
        private final Map<String, Integer> values = new LinkedHashMap<>();
        private final Map<String, Integer> dateShapes = new LinkedHashMap<>();

        private Sample(String type) {
            text = isTextType(type) || (type != null && type.toUpperCase(java.util.Locale.ROOT).contains("DATE"));
        }

        private void observe(Object value) {
            if (value == null) {
                nulls++;
            } else if (text && value instanceof String str && !str.isBlank() && str.length() <= 100) {
                values.merge(str, 1, Integer::sum);
                String shape = dateShape(str);
                if (shape != null) {
                    dateShapes.merge(shape, 1, Integer::sum);
                }
            }
        }

        private SqlCatalog.ColumnProfile profile(int rows) {
            String shape = dateShapes.entrySet().stream().max(Comparator.comparingInt(Map.Entry::getValue))
                    .filter(entry -> entry.getValue() * 2L > rows - nulls).map(Map.Entry::getKey).orElse(null);
            var byFrequency = values.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                    .map(Map.Entry::getKey).toList();
            return new SqlCatalog.ColumnProfile(rows, nulls, values.size(), shape, byFrequency);
        }
    }

    private static String dateShape(String value) {
        if (value.matches("\\d{4}-\\d{2}-\\d{2}[ T]\\d{2}:\\d{2}.*")) {
            return "YYYY-MM-DD plus time";
        }
        if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return "YYYY-MM-DD";
        }
        if (value.matches("\\d{4}/\\d{1,2}/\\d{1,2}")) {
            return "YYYY/M/D";
        }
        return null;
    }

    private ColumnDescription description(String tableName, String columnName) {
        Map<String, ColumnDescription> tableDescriptions = descriptions().get(tableName);
        if (tableDescriptions == null) {
            return ColumnDescription.empty();
        }
        return tableDescriptions.getOrDefault(columnName, ColumnDescription.empty());
    }

    private Map<String, Map<String, ColumnDescription>> descriptions() {
        if (descriptions == null) {
            descriptions = BirdDatabaseDescriptionLoader.load(sqlitePath);
        }
        return descriptions;
    }

    /**
     * 只对文本字段采集示例值：取 distinct，最多 5 条，与生产 M-Schema 的采样策略保持一致。
     */
    private List<String> fetchExamples(Connection conn, String tableName, String colName, String type) {
        if (!isTextType(type)) {
            return List.of();
        }
        String sql = "SELECT DISTINCT " + quoteIdent(colName)
                + " FROM " + quoteIdent(tableName)
                + " WHERE " + quoteIdent(colName) + " IS NOT NULL LIMIT " + MAX_EXAMPLE_VALUES;
        List<String> values = new ArrayList<>();
        try (Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {
            while (rs.next()) {
                Object v = rs.getObject(1);
                if (v != null) {
                    String s = String.valueOf(v);
                    if (!s.isEmpty()) {
                        values.add(s);
                    }
                }
            }
        } catch (SQLException e) {
            log.debug("[bird-eval] 示例值采集失败 {}.{}: {}", tableName, colName, e.getMessage());
            return List.of();
        }
        return values;
    }

    private Connection openReadOnly() throws SQLException {
        org.sqlite.SQLiteConfig config = new org.sqlite.SQLiteConfig();
        config.setReadOnly(true);
        return DriverManager.getConnection(jdbcUrl, config.toProperties());
    }

    private static boolean isTextType(String type) {
        if (type == null) {
            return true;
        }
        String t = type.toUpperCase();
        return t.contains("CHAR") || t.contains("TEXT") || t.contains("CLOB") || t.isBlank();
    }

    private static String quoteIdent(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }

    private static String deriveDbId(String sqlitePath) {
        String normalized = sqlitePath.replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String file = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        int dot = file.lastIndexOf('.');
        return dot > 0 ? file.substring(0, dot) : file;
    }

    private record ColumnDef(String name, String type, boolean notNull, boolean pk) {
    }

    private record CachedCatalog(String fingerprint, SqlCatalog snapshot) { }
}
