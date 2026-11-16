package pl.course.ascat.collection;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import pl.course.ascat.db.SqlParams;

/** Direct JDBC access to the collections and collection_samples tables. */
@Repository
public class CollectionRepository {

    private final JdbcTemplate jdbc;

    public CollectionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record CollectionRow(long id, String name, long ownerId) {
    }

    private static final RowMapper<CollectionRow> MAPPER = (rs, num) ->
            new CollectionRow(rs.getLong("collection_id"), rs.getString("name"), rs.getLong("owner_id"));

    /** Collections belong to one owner; callers only ever see their own. */
    public List<CollectionRow> listForOwner(long ownerId) {
        return jdbc.query("""
                SELECT collection_id, name, owner_id
                FROM collections
                WHERE owner_id = ?
                ORDER BY name, collection_id
                """, MAPPER, ownerId);
    }

    public Optional<CollectionRow> findById(long collectionId) {
        return jdbc.query("SELECT collection_id, name, owner_id FROM collections WHERE collection_id = ?",
                MAPPER, collectionId).stream().findFirst();
    }

    public int sampleCount(long collectionId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM collection_samples WHERE collection_id = ?", Integer.class, collectionId);
        return count == null ? 0 : count;
    }

    public long insert(String name, long ownerId) {
        return SqlParams.insertReturningLong(jdbc,
                "INSERT INTO collections (name, owner_id) VALUES (?, ?) RETURNING collection_id", name, ownerId);
    }

    public int delete(long collectionId) {
        return jdbc.update("DELETE FROM collections WHERE collection_id = ?", collectionId);
    }

    public int attachSample(long collectionId, long sampleId) {
        return jdbc.update("INSERT INTO collection_samples (collection_id, sample_id) VALUES (?, ?)",
                collectionId, sampleId);
    }

    public int detachSample(long collectionId, long sampleId) {
        return jdbc.update("DELETE FROM collection_samples WHERE collection_id = ? AND sample_id = ?",
                collectionId, sampleId);
    }

    public boolean containsSample(long collectionId, long sampleId) {
        return !jdbc.queryForList(
                "SELECT 1 FROM collection_samples WHERE collection_id = ? AND sample_id = ?",
                Integer.class, collectionId, sampleId).isEmpty();
    }
}
