package pl.course.ascat.db;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

/** Small helper for parameterised SQL executed through JDBC. */
public final class SqlParams {

    private SqlParams() {
    }

    public static void set(PreparedStatement ps, Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            int index = i + 1;
            Object value = values[i];
            if (value == null) {
                ps.setNull(index, Types.OTHER);
            } else {
                ps.setObject(index, value);
            }
        }
    }

    public static PreparedStatement prepare(Connection connection, String sql, Object... values) throws SQLException {
        PreparedStatement ps = connection.prepareStatement(sql);
        set(ps, values);
        return ps;
    }

    /** PreparedStatementCreator for a parameterised statement, usable with JdbcTemplate.query. */
    public static org.springframework.jdbc.core.PreparedStatementCreator creator(String sql, Object... values) {
        return connection -> prepare(connection, sql, values);
    }

    /** Executes an INSERT ... RETURNING statement and reads the single returned column. */
    public static long insertReturningLong(org.springframework.jdbc.core.JdbcTemplate jdbc, String sql, Object... values) {
        Long value = jdbc.query(creator(sql, values), rs -> rs.next() ? rs.getLong(1) : null);
        if (value == null) {
            throw new IllegalStateException("INSERT ... RETURNING produced no row: " + sql);
        }
        return value;
    }

    /** Calls a PL/pgSQL function, e.g. SELECT restore_sample(?, ?). */
    public static void callFunction(org.springframework.jdbc.core.JdbcTemplate jdbc, String sql, Object... values) {
        org.springframework.jdbc.core.PreparedStatementCallback<Void> callback = ps -> {
            set(ps, values);
            ps.execute();
            return null;
        };
        jdbc.execute(sql, callback);
    }
}
