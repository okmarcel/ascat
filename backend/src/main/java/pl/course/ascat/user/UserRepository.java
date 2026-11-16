package pl.course.ascat.user;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import pl.course.ascat.db.SqlParams;

/** Direct access to the users table; no ORM layer. */
@Repository
public class UserRepository {

    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record UserRow(long id, String username, String email, String passwordHash, String role, boolean active) {
    }

    private static final RowMapper<UserRow> MAPPER = (ResultSet rs, int row) -> new UserRow(
            rs.getLong("user_id"),
            rs.getString("username"),
            rs.getString("email"),
            rs.getString("password_hash"),
            rs.getString("role"),
            rs.getBoolean("is_active"));

    private static final String COLUMNS =
            "user_id, username, email, password_hash, role, is_active";

    public long insert(String username, String email, String passwordHash, String role) {
        return SqlParams.insertReturningLong(jdbc,
                "INSERT INTO users (username, email, password_hash, role) VALUES (?, ?, ?, ?) RETURNING user_id",
                username, email, passwordHash, role);
    }

    public Optional<UserRow> findByUsername(String username) {
        return optional(jdbc.query("SELECT " + COLUMNS + " FROM users WHERE lower(username) = lower(?)", MAPPER, username));
    }

    public Optional<UserRow> findById(long userId) {
        return optional(jdbc.query("SELECT " + COLUMNS + " FROM users WHERE user_id = ?", MAPPER, userId));
    }

    public boolean isActive(long userId) {
        return findById(userId).map(UserRow::active).orElse(false);
    }

    /** Sets account status; returns the number of updated rows. */
    public int setActive(long userId, boolean active) {
        return jdbc.update("UPDATE users SET is_active = ? WHERE user_id = ?", active, userId);
    }

    /** Records a successful login in login_events. */
    public void recordLogin(long userId) {
        jdbc.update("INSERT INTO login_events (user_id) VALUES (?)", userId);
    }

    private Optional<UserRow> optional(java.util.List<UserRow> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
