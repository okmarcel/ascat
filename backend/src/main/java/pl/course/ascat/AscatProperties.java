package pl.course.ascat;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;

@ConfigurationProperties(prefix = "ascat")
public record AscatProperties(Jwt jwt, String storageDir, Reports reports) {

    public record Jwt(String secret, Duration expiration) {
    }

    public record Reports(boolean activityAdminOnly) {
    }

    /** Absolute path of the audio storage directory. */
    public Path storagePath() {
        return Path.of(storageDir).toAbsolutePath().normalize();
    }
}
