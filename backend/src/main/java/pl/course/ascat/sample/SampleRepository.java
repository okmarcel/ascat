package pl.course.ascat.sample;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import pl.course.ascat.db.SqlParams;
import pl.course.ascat.web.ApiException;

/**
 * Direct SQL access to samples, tags, ratings and downloads.
 *
 * The catalog listing reads the v_active_catalog view; soft delete and restore go
 * through the PL/pgSQL functions defined in the database migration.
 */
@Repository
public class SampleRepository {

    private final JdbcTemplate jdbc;

    public SampleRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record SampleRow(
            long id,
            String name,
            BigDecimal lengthSeconds,
            Integer bpm,
            String fileFormat,
            Instant uploadDate,
            String storageKey,
            long ownerId,
            String owner,
            long downloadCount,
            long ratingCount,
            BigDecimal averageRating) {
    }

    /** Filter + ordering + pagination for the catalog listing. */
    public record CatalogQuery(
            String namePattern,
            Integer bpmMin,
            Integer bpmMax,
            String tag,
            String owner,
            OffsetDateTime dateFrom,
            OffsetDateTime dateTo,
            String orderClause,
            int limit,
            int offset) {
    }

    private static final RowMapper<SampleRow> MAPPER = (ResultSet rs, int row) -> new SampleRow(
            rs.getLong("sample_id"),
            rs.getString("name"),
            rs.getBigDecimal("length_seconds"),
            rs.getObject("bpm", Integer.class),
            rs.getString("file_format"),
            rs.getTimestamp("upload_date").toInstant(),
            rs.getString("storage_key"),
            rs.getLong("owner_id"),
            rs.getString("owner"),
            rs.getLong("download_count"),
            rs.getLong("rating_count"),
            rs.getBigDecimal("average_rating"));

    private static final String LIST_COLUMNS = """
            SELECT c.sample_id, c.name, c.length_seconds, c.bpm, c.file_format, c.upload_date, c.storage_key,
                   c.owner_id, c.owner,
                   (SELECT COUNT(*) FROM downloads d WHERE d.sample_id = c.sample_id) AS download_count,
                   (SELECT COUNT(*) FROM ratings r WHERE r.sample_id = c.sample_id) AS rating_count,
                   (SELECT ROUND(AVG(r.rating), 2) FROM ratings r WHERE r.sample_id = c.sample_id) AS average_rating
            """;

    public List<SampleRow> search(CatalogQuery query) {
        List<Object> params = new ArrayList<>();
        String sql = LIST_COLUMNS
                + "FROM v_active_catalog c"
                + whereClause(query, params)
                + " ORDER BY " + query.orderClause()
                + " LIMIT ? OFFSET ?";
        params.add(query.limit());
        params.add(query.offset());
        return jdbc.query(sql, MAPPER, params.toArray());
    }

    public long count(CatalogQuery query) {
        List<Object> params = new ArrayList<>();
        String sql = "SELECT COUNT(*) FROM v_active_catalog c" + whereClause(query, params);
        Long total = jdbc.queryForObject(sql, Long.class, params.toArray());
        return total == null ? 0 : total;
    }

    public Optional<SampleRow> findActive(long sampleId) {
        return first(jdbc.query(LIST_COLUMNS + "FROM v_active_catalog c WHERE c.sample_id = ?", MAPPER, sampleId));
    }

    public List<SampleDto> listInCollection(long collectionId) {
        return jdbc.query(LIST_COLUMNS + """
                FROM collection_samples cs
                JOIN v_active_catalog c ON c.sample_id = cs.sample_id
                WHERE cs.collection_id = ?
                ORDER BY c.upload_date DESC, c.sample_id
                """, MAPPER, collectionId).stream().map(SampleDto::from).toList();
    }

    /** Row regardless of the deletion flag; used to tell "deleted" apart from "missing". */
    public Optional<SampleRow> findAny(long sampleId) {
        String sql = """
                SELECT s.sample_id, s.name, s.length_seconds, s.bpm, s.file_format, s.upload_date, s.storage_key,
                       s.owner_id, u.username AS owner,
                       (SELECT COUNT(*) FROM downloads d WHERE d.sample_id = s.sample_id) AS download_count,
                       (SELECT COUNT(*) FROM ratings r WHERE r.sample_id = s.sample_id) AS rating_count,
                       (SELECT ROUND(AVG(r.rating), 2) FROM ratings r WHERE r.sample_id = s.sample_id) AS average_rating
                FROM samples s JOIN users u ON u.user_id = s.owner_id
                WHERE s.sample_id = ?
                """;
        return first(jdbc.query(sql, MAPPER, sampleId));
    }

    public boolean isDeleted(long sampleId) {
        List<Boolean> flags = jdbc.queryForList("SELECT is_deleted FROM samples WHERE sample_id = ?", Boolean.class, (int) sampleId);
        return !flags.isEmpty() && flags.get(0);
    }

    public long ownerId(long sampleId) {
        List<Long> owners = jdbc.queryForList("SELECT owner_id FROM samples WHERE sample_id = ? FOR UPDATE", Long.class, (int) sampleId);
        if (owners.isEmpty()) {
            throw ApiException.notFound("Sample " + sampleId + " does not exist");
        }
        return owners.get(0);
    }

    public List<String> tagsFor(long sampleId) {
        return jdbc.queryForList("""
                SELECT t.name FROM tags t JOIN sample_tags st ON st.tag_id = t.tag_id
                WHERE st.sample_id = ? ORDER BY t.name
                """, String.class, sampleId);
    }

    public long insert(long ownerId, String name, BigDecimal lengthSeconds, Integer bpm, String fileFormat, String storageKey) {
        return SqlParams.insertReturningLong(jdbc,
                """
                INSERT INTO samples (owner_id, name, length_seconds, bpm, file_format, storage_key)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING sample_id
                """,
                ownerId, name, lengthSeconds, bpm, fileFormat, storageKey);
    }

    /** Updates only the metadata fields that were supplied. */
    public int updateMetadata(long sampleId, String name, BigDecimal lengthSeconds, Integer bpm) {
        List<String> assignments = new ArrayList<>();
        List<Object> params = new ArrayList<>();
        if (name != null) {
            assignments.add("name = ?");
            params.add(name);
        }
        if (lengthSeconds != null) {
            assignments.add("length_seconds = ?");
            params.add(lengthSeconds);
        }
        if (bpm != null) {
            assignments.add("bpm = ?");
            params.add(bpm);
        }
        params.add(sampleId);
        return jdbc.update("UPDATE samples SET " + String.join(", ", assignments)
                + " WHERE sample_id = ? AND NOT is_deleted", params.toArray());
    }

    /** The database function signature is (integer, integer); binding longs would not resolve it. */
    public void softDelete(long sampleId, long userId) {
        SqlParams.callFunction(jdbc, "SELECT soft_delete_sample(?, ?)", (int) sampleId, (int) userId);
    }

    /** Atomically checks archival state and returns the key only for the row actually deleted. */
    public Optional<String> hardDelete(long sampleId) {
        return jdbc.queryForList("""
                DELETE FROM samples WHERE sample_id = ? AND is_deleted
                RETURNING storage_key
                """, String.class, sampleId).stream().findFirst();
    }

    public void recordDownload(long userId, long sampleId) {
        jdbc.update("INSERT INTO downloads (user_id, sample_id) VALUES (?, ?)", userId, sampleId);
    }

    public long insertRating(long userId, long sampleId, int rating) {
        return SqlParams.insertReturningLong(jdbc,
                "INSERT INTO ratings (user_id, sample_id, rating) VALUES (?, ?, ?) RETURNING rating_id",
                userId, sampleId, rating);
    }

    /** Creates missing tags and links them to the sample; existing links are left untouched. */
    public void attachTags(long sampleId, List<String> tagNames) {
        for (String tagName : tagNames) {
            jdbc.update("INSERT INTO tags (name) VALUES (?) ON CONFLICT (lower(name)) DO NOTHING", tagName);
            jdbc.update("""
                    INSERT INTO sample_tags (sample_id, tag_id)
                    SELECT ?, t.tag_id FROM tags t WHERE lower(t.name) = lower(?)
                    ON CONFLICT DO NOTHING
                    """, sampleId, tagName);
        }
    }

    public int detachTag(long sampleId, String tagName) {
        return jdbc.update("""
                DELETE FROM sample_tags st USING tags t
                WHERE st.sample_id = ? AND st.tag_id = t.tag_id AND lower(t.name) = lower(?)
                """, sampleId, tagName);
    }

    public boolean tagExists(String tagName) {
        return !jdbc.queryForList("SELECT 1 FROM tags WHERE lower(name) = lower(?)", Integer.class, tagName).isEmpty();
    }

    private String whereClause(CatalogQuery query, List<Object> params) {
        List<String> conditions = new ArrayList<>();
        if (query.namePattern() != null) {
            conditions.add("c.name ILIKE ?");
            params.add(query.namePattern());
        }
        if (query.bpmMin() != null) {
            conditions.add("c.bpm >= ?");
            params.add(query.bpmMin());
        }
        if (query.bpmMax() != null) {
            conditions.add("c.bpm <= ?");
            params.add(query.bpmMax());
        }
        if (query.tag() != null) {
            conditions.add("""
                    EXISTS (SELECT 1 FROM sample_tags st JOIN tags t ON t.tag_id = st.tag_id
                            WHERE st.sample_id = c.sample_id AND lower(t.name) = lower(?))
                    """);
            params.add(query.tag());
        }
        if (query.owner() != null) {
            conditions.add("lower(c.owner) = lower(?)");
            params.add(query.owner());
        }
        if (query.dateFrom() != null) {
            conditions.add("c.upload_date >= ?");
            params.add(query.dateFrom());
        }
        if (query.dateTo() != null) {
            conditions.add("c.upload_date <= ?");
            params.add(query.dateTo());
        }
        return conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);
    }

    private Optional<SampleRow> first(List<SampleRow> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
