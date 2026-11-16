package pl.course.ascat.tag;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import pl.course.ascat.db.SqlParams;

/** Direct JDBC access to the tags table and the v_tag_usage view. */
@Repository
public class TagRepository {

    private final JdbcTemplate jdbc;

    public TagRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record TagRow(String name, long activeSampleCount) {
    }

    /** Tag usage comes from the database view, so archived samples are excluded exactly as the view decides. */
    public List<TagRow> list() {
        return jdbc.query("""
                SELECT tag_name, active_sample_count FROM v_tag_usage ORDER BY tag_name
                """, (rs, num) -> new TagRow(rs.getString("tag_name"), rs.getLong("active_sample_count")));
    }

    public boolean exists(String tagName) {
        return !jdbc.queryForList("SELECT 1 FROM tags WHERE lower(name) = lower(?)", Integer.class, tagName).isEmpty();
    }

    public long insert(String tagName) {
        return SqlParams.insertReturningLong(jdbc, "INSERT INTO tags (name) VALUES (?) RETURNING tag_id", tagName);
    }

    public int delete(String tagName) {
        return jdbc.update("DELETE FROM tags WHERE lower(name) = lower(?)", tagName);
    }
}
