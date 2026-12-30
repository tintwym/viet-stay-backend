package dev.tintwym.backend;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * Document store for the admin workspace. Records are cached in memory and written through to Postgres.
 * Stored maps are never mutated in place.
 */
@Component
public class AdminStore {
    static final int MAX_RECORD_CHARS = 200_000;
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final DatabaseStore db;
    private final ObjectMapper mapper;
    private final Map<String, Map<String, Map<String, Object>>> data = new LinkedHashMap<>();
    private final Map<String, DatabaseStore.AdminFileRow> files = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private volatile boolean loaded;
    private volatile long retryPublicLoadAt;

    public AdminStore(DatabaseStore db, ObjectMapper mapper) {
        this.db = db;
        this.mapper = mapper;
    }

    private synchronized void ensureLoaded() {
        if (loaded) return;
        if (db.isEnabled()) {
            if (!db.isReady()) db.initialize();
            if (!db.isReady()) throw new ApiException(503, "Database is unavailable. Please try again.");
            for (DatabaseStore.AdminRecordRow row : db.listAdminRecords()) {
                data.computeIfAbsent(row.collection(), k -> new LinkedHashMap<>()).put(row.id(), row.payload());
            }
        }
        loaded = true;
    }

    /** Public-site reads must keep working when admin data cannot be loaded. */
    boolean available() {
        if (loaded) return true;
        // Loading can block for seconds while the database is down, and one request reads many records.
        if (System.currentTimeMillis() < retryPublicLoadAt) return false;
        synchronized (this) {
            if (loaded) return true;
            if (System.currentTimeMillis() < retryPublicLoadAt) return false;
            try {
                ensureLoaded();
                return true;
            } catch (ApiException exception) {
                retryPublicLoadAt = System.currentTimeMillis() + 30_000L;
                return false;
            }
        }
    }

    String newId(String prefix) {
        byte[] buffer = new byte[8];
        random.nextBytes(buffer);
        return prefix + "_" + HexFormat.of().formatHex(buffer);
    }

    synchronized Map<String, List<Map<String, Object>>> all() {
        ensureLoaded();
        Map<String, List<Map<String, Object>>> out = new LinkedHashMap<>();
        data.forEach((key, rows) -> out.put(key, new ArrayList<>(rows.values())));
        return out;
    }

    synchronized List<Map<String, Object>> list(String collection) {
        ensureLoaded();
        Map<String, Map<String, Object>> rows = data.get(collection);
        return rows == null ? List.of() : new ArrayList<>(rows.values());
    }

    List<Map<String, Object>> safeList(String collection) {
        return available() ? list(collection) : List.of();
    }

    synchronized @Nullable Map<String, Object> find(String collection, @Nullable String id) {
        ensureLoaded();
        Map<String, Map<String, Object>> rows = data.get(collection);
        return rows == null || id == null ? null : rows.get(id);
    }

    Map<String, Object> get(String collection, @Nullable String id) {
        if (!available()) return Map.of();
        Map<String, Object> row = find(collection, id);
        return row == null ? Map.of() : row;
    }

    Map<String, Object> settings() {
        return get("settings", "global");
    }

    Map<String, Object> normalize(String id, Map<String, Object> input, @Nullable Map<String, Object> previous) {
        String json;
        try {
            json = mapper.writeValueAsString(input);
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid record");
        }
        if (json.length() > MAX_RECORD_CHARS) throw new ApiException(413, "This record is too large");
        Map<String, Object> copy;
        try {
            copy = mapper.readValue(json, MAP_TYPE);
        } catch (Exception exception) {
            throw new ApiException(400, "Invalid record");
        }
        String now = Instant.now().toString();
        copy.put("id", id);
        Object created = previous != null ? previous.get("createdAt") : copy.get("createdAt");
        copy.put("createdAt", created instanceof String s && !s.isBlank() ? s : now);
        copy.put("updatedAt", now);
        return copy;
    }

    synchronized Map<String, Object> put(String collection, String id, Map<String, Object> input) {
        ensureLoaded();
        Map<String, Object> row = normalize(id, input, find(collection, id));
        if (db.isEnabled()) {
            db.saveAdminRecords(List.of(new DatabaseStore.AdminRecordRow(collection, id, row)), false, List.of());
        }
        data.computeIfAbsent(collection, k -> new LinkedHashMap<>()).put(id, row);
        return row;
    }

    synchronized Map<String, Object> patch(String collection, String id, Map<String, Object> changes) {
        Map<String, Object> merged = new LinkedHashMap<>();
        Map<String, Object> current = find(collection, id);
        if (current != null) merged.putAll(current);
        merged.putAll(changes);
        return put(collection, id, merged);
    }

    synchronized void delete(String collection, String id) {
        ensureLoaded();
        if (db.isEnabled()) db.deleteAdminRecord(collection, id);
        Map<String, Map<String, Object>> rows = data.get(collection);
        if (rows != null) rows.remove(id);
    }

    synchronized void replaceAll(List<DatabaseStore.AdminRecordRow> rows, List<String> keep) {
        ensureLoaded();
        if (db.isEnabled()) db.saveAdminRecords(rows, true, keep);
        data.keySet().removeIf(key -> !keep.contains(key));
        for (DatabaseStore.AdminRecordRow row : rows) {
            data.computeIfAbsent(row.collection(), k -> new LinkedHashMap<>()).put(row.id(), row.payload());
        }
    }

    void saveFile(DatabaseStore.AdminFileRow file) {
        ensureLoaded();
        if (db.isEnabled()) db.saveAdminFile(file);
        else files.put(file.id(), file);
    }

    @Nullable DatabaseStore.AdminFileRow findFile(String id) {
        ensureLoaded();
        return db.isEnabled() ? db.findAdminFile(id) : files.get(id);
    }

    void deleteFile(String id) {
        ensureLoaded();
        if (db.isEnabled()) db.deleteAdminFile(id);
        else files.remove(id);
    }

    // ------------------------------------------------------------ typed readers

    static String str(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        return value == null ? "" : String.valueOf(value).trim();
    }

    static String str(Map<String, Object> row, String key, String fallback) {
        String value = str(row, key);
        return value.isEmpty() ? fallback : value;
    }

    static double num(Map<String, Object> row, String key, double fallback) {
        Object value = row == null ? null : row.get(key);
        if (value instanceof Number n) return n.doubleValue();
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    static boolean bool(Map<String, Object> row, String key, boolean fallback) {
        Object value = row == null ? null : row.get(key);
        if (value instanceof Boolean b) return b;
        if ("true".equals(value)) return true;
        if ("false".equals(value)) return false;
        return fallback;
    }

    static List<String> strings(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(v -> v != null).map(String::valueOf).toList();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        return value instanceof Map<?, ?> ? (Map<String, Object>) value : Map.of();
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> objs(Map<String, Object> row, String key) {
        Object value = row == null ? null : row.get(key);
        if (!(value instanceof List<?> list)) return List.of();
        return list.stream().filter(v -> v instanceof Map<?, ?>).map(v -> (Map<String, Object>) v).toList();
    }
}
