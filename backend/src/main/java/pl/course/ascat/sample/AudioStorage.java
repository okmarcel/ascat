package pl.course.ascat.sample;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import pl.course.ascat.AscatProperties;
import pl.course.ascat.web.ApiException;

/** Physical audio files under ascat.storage.dir, keyed by the samples.storage_key column. */
@Component
public class AudioStorage {

    private final Path directory;

    public AudioStorage(AscatProperties properties) {
        this.directory = properties.storagePath();
        try {
            Files.createDirectories(directory);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot create audio storage directory " + directory, ex);
        }
    }

    public Path directory() {
        return directory;
    }

    /** Resolves a storage key inside the storage directory, rejecting path traversal. */
    public Path resolve(String storageKey) {
        Path target = directory.resolve(storageKey).normalize();
        if (!target.startsWith(directory)) {
            throw ApiException.badRequest("Storage key escapes the storage directory");
        }
        return target;
    }

    public Path save(String storageKey, MultipartFile file) {
        Path target = resolve(storageKey);
        try (var input = file.getInputStream()) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not store audio file " + storageKey, ex);
        }
        return target;
    }

    public boolean exists(String storageKey) {
        return Files.isRegularFile(resolve(storageKey));
    }

    public long size(String storageKey) throws IOException {
        return Files.size(resolve(storageKey));
    }

    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolve(storageKey));
        } catch (IOException ex) {
            throw new UncheckedIOException("Could not delete audio file " + storageKey, ex);
        }
    }
}
