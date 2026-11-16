package pl.course.ascat.admin;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import pl.course.ascat.db.SqlParams;

/** Admin reads over the v_admin_* views and the restore_sample PL/pgSQL function. */
@Repository
public class AdminRepository {

    private final JdbcTemplate jdbc;

    public AdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record DeletedRow(long sampleId, String name, String fileFormat, Instant uploadDate,
                             long ownerId, String owner, long downloadCount, long ratingCount) {
    }

    public record UserOverviewRow(long userId, String username, String email, String role, boolean active,
                                  long totalSamples, long deletedSamples, Instant lastLogin) {
    }

    public List<DeletedRow> deletedSamples() {
        return jdbc.query("""
                SELECT sample_id, name, file_format, upload_date, owner_id, owner, download_count, rating_count
                FROM v_admin_deleted_samples
                ORDER BY upload_date DESC, sample_id
                """, (rs, num) -> new DeletedRow(
                rs.getLong("sample_id"), rs.getString("name"), rs.getString("file_format"),
                rs.getTimestamp("upload_date").toInstant(), rs.getLong("owner_id"), rs.getString("owner"),
                rs.getLong("download_count"), rs.getLong("rating_count")));
    }

    public List<UserOverviewRow> usersOverview() {
        return jdbc.query("""
                SELECT user_id, username, email, role, is_active, total_samples_count, deleted_samples_count, last_login_at
                FROM v_admin_users_overview
                ORDER BY username
                """, (rs, num) -> new UserOverviewRow(
                rs.getLong("user_id"), rs.getString("username"), rs.getString("email"), rs.getString("role"),
                rs.getBoolean("is_active"), rs.getLong("total_samples_count"), rs.getLong("deleted_samples_count"),
                rs.getTimestamp("last_login_at") == null ? null : rs.getTimestamp("last_login_at").toInstant()));
    }

    /** The database function signature is (integer, integer); binding longs would not resolve it. */
    public void restore(long sampleId, long adminId) {
        SqlParams.callFunction(jdbc, "SELECT restore_sample(?, ?)", (int) sampleId, (int) adminId);
    }
}
