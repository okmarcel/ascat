package pl.course.ascat.tag;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class TagRepository {
    private final JdbcTemplate jdbc;

    public TagRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TagDto> findAll() {
        return jdbc.query(
            "SELECT tag_id, name FROM tags ORDER BY lower(name), name",
            (rs, rowNum) -> new TagDto(rs.getInt("tag_id"), rs.getString("name"))
        );
    }

    public TagDto create(String name) {
        String trimmed = name.trim();
        Integer id = jdbc.queryForObject(
            "INSERT INTO tags (name) VALUES (?) RETURNING tag_id",
            Integer.class,
            trimmed
        );
        return new TagDto(id, trimmed);
    }
}
