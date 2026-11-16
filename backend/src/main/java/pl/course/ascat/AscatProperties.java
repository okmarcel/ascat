package pl.course.ascat;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;

@ConfigurationProperties(prefix = "ascat")
public record AscatProperties(Jwt jwt, Storage storage, Reports reports) {

    public record Jwt(String secret, Duration expiration) {
    }

    public record Storage(String dir) {
    }

    public record Reports(boolean activityAdminOnly) {
    }

    /** Absolute path of the audio storage directory. */
    public Path storagePath() {
        if (storage == null || storage.dir() == null || storage.dir().isBlank()) {
            throw new IllegalStateException("ascat.storage.dir must be configured");
        }
        return Path.of(storage.dir()).toAbsolutePath().normalize();
    }
}
