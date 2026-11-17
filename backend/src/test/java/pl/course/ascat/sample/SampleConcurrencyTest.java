package pl.course.ascat.sample;

import static org.junit.jupiter.api.Assertions.*;
import java.sql.*;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Opt-in: point ASCAT_TEST_DB_URL at a disposable database with all migrations applied. */
@EnabledIfEnvironmentVariable(named = "ASCAT_TEST_DB_URL", matches = ".+")
class SampleConcurrencyTest {
    private Connection owner;
    private long userId, sampleId, collectionId;
    private Connection connect(String user) throws SQLException {
        return DriverManager.getConnection(System.getenv("ASCAT_TEST_DB_URL"), user,
                System.getenv().getOrDefault("ASCAT_TEST_DB_PASSWORD", "permission-test-password"));
    }
    private long id(String sql) throws SQLException {
        try (var statement = owner.createStatement(); var rows = statement.executeQuery(sql)) {
            rows.next(); return rows.getLong(1);
        }
    }
    @BeforeEach void setUp() throws Exception {
        owner = connect(System.getenv().getOrDefault("ASCAT_TEST_DB_OWNER", "ascat_owner"));
        String token = UUID.randomUUID().toString();
        userId = id("INSERT INTO users(username,email,password_hash) VALUES ('" + token
                + "','" + token + "@example.test','test-only') RETURNING user_id");
        sampleId = id("INSERT INTO samples(owner_id,name,length_seconds,file_format,storage_key) VALUES ("
                + userId + ",'Concurrent',1,'wav','" + token + "') RETURNING sample_id");
        collectionId = id("INSERT INTO collections(owner_id,name) VALUES (" + userId
                + ",'Concurrent') RETURNING collection_id");
    }
    @AfterEach void cleanUp() throws Exception {
        if (owner == null) return;
        try (var statement = owner.createStatement()) {
            statement.executeUpdate("DELETE FROM samples WHERE sample_id=" + sampleId);
            statement.executeUpdate("DELETE FROM downloads WHERE user_id=" + userId);
            statement.executeUpdate("DELETE FROM collections WHERE owner_id=" + userId);
            statement.executeUpdate("DELETE FROM users WHERE user_id=" + userId);
        } finally { owner.close(); }
    }
    @ParameterizedTest
    @CsvSource({"rating,true", "download,true", "collection,true",
                "rating,false", "download,false", "collection,false"})
    void writesAndDeletionSerializeInEitherOrder(String operation, boolean deleteFirst) throws Exception {
        String write = switch (operation) {
            case "rating" -> "INSERT INTO ratings(user_id,sample_id,rating) VALUES (" + userId + "," + sampleId + ",5)";
            case "download" -> "INSERT INTO downloads(user_id,sample_id) VALUES (" + userId + "," + sampleId + ")";
            default -> "INSERT INTO collection_samples VALUES (" + collectionId + "," + sampleId + ")";
        };
        String delete = "SELECT soft_delete_sample(" + sampleId + "," + userId + ")";
        try (var first = connect("ascat_app"); var second = connect("ascat_app");
             var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            try (var statement = first.createStatement()) { statement.execute(deleteFirst ? delete : write); }
            int pid;
            try (var statement = second.createStatement(); var rows = statement.executeQuery("SELECT pg_backend_pid()")) {
                rows.next(); pid = rows.getInt(1);
            }
            Future<String> result = executor.submit(() -> {
                try (var statement = second.createStatement()) {
                    statement.execute("SET LOCAL lock_timeout = '10s'");
                    statement.execute(deleteFirst ? write : delete);
                    second.commit(); return "committed";
                } catch (SQLException failure) {
                    second.rollback(); return failure.getSQLState();
                }
            });
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                boolean waiting = false;
                while (System.nanoTime() < deadline && !result.isDone()) {
                    try (var statement = owner.createStatement(); var rows = statement.executeQuery(
                            "SELECT wait_event_type FROM pg_stat_activity WHERE pid=" + pid)) {
                        waiting = rows.next() && "Lock".equals(rows.getString(1));
                    }
                    if (waiting) break;
                    Thread.sleep(10);
                }
                assertTrue(waiting, "Second operation must wait for the sample lock");
                first.commit();
                assertEquals(deleteFirst ? "A0409" : "committed", result.get(5, TimeUnit.SECONDS));
            } finally { first.rollback(); }
        }
    }
}
