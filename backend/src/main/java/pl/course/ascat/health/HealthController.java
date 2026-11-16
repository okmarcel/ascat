package pl.course.ascat.health;

import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public readiness probe; a database failure surfaces as a 500 through the exception advice. */
@RestController
public class HealthController {

    private final JdbcTemplate jdbc;

    public HealthController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record HealthResponse(String status, String database, String application, Instant time) {
    }

    @GetMapping("/health")
    public HealthResponse health() {
        Integer probe = jdbc.queryForObject("SELECT 1 AS ok", Integer.class);
        return new HealthResponse(
                probe != null ? "UP" : "DOWN",
                probe != null ? "UP" : "DOWN",
                "ascat-backend",
                Instant.now());
    }
}
