package pl.course.ascat.report;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Read-only access to the report views defined in database/migrations/01_views_functions_grants.sql. */
@Repository
public class ReportRepository {

    private final JdbcTemplate jdbc;

    public ReportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record PopularityRow(long sampleId, String name, String owner, long downloadCount,
                                long ratingCount, BigDecimal averageRating) {
    }

    public record ActivityRow(long userId, String username, boolean active, long uploadCount,
                              long downloadCount, long ratingCount, long loginCount, Instant lastLogin) {
    }

    public record TagUsageRow(String tag, long activeSampleCount) {
    }

    public List<PopularityRow> popularity() {
        return jdbc.query("""
                SELECT sample_id, sample_name, owner, download_count, rating_count, average_rating
                FROM v_sample_popularity
                ORDER BY download_count DESC, rating_count DESC, sample_id
                """, (rs, num) -> new PopularityRow(
                rs.getLong("sample_id"), rs.getString("sample_name"), rs.getString("owner"),
                rs.getLong("download_count"), rs.getLong("rating_count"), rs.getBigDecimal("average_rating")));
    }

    public List<ActivityRow> activity() {
        return jdbc.query("""
                SELECT user_id, username, is_active, upload_count, download_count, rating_count, login_count, last_login_at
                FROM v_user_activity
                ORDER BY username
                """, (rs, num) -> new ActivityRow(
                rs.getLong("user_id"), rs.getString("username"), rs.getBoolean("is_active"),
                rs.getLong("upload_count"), rs.getLong("download_count"), rs.getLong("rating_count"),
                rs.getLong("login_count"),
                rs.getTimestamp("last_login_at") == null ? null : rs.getTimestamp("last_login_at").toInstant()));
    }

    public List<TagUsageRow> tagUsage() {
        return jdbc.query("""
                SELECT tag_name, active_sample_count
                FROM v_tag_usage
                ORDER BY active_sample_count DESC, tag_name
                """, (rs, num) -> new TagUsageRow(rs.getString("tag_name"), rs.getLong("active_sample_count")));
    }
}
