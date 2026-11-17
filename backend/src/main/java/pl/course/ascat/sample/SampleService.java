package pl.course.ascat.sample;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.web.ApiException;

/** Catalog, upload, metadata, deletion, download, tag and rating operations on samples. */
@Service
public class SampleService {

    private static final Logger log = LoggerFactory.getLogger(SampleService.class);

    public static final List<String> FORMATS = List.of("wav", "mp3", "flac", "ogg");

    private static final Map<String, String> SORTS = Map.of(
            "recent", "c.upload_date DESC, c.sample_id DESC",
            "name", "c.name ASC, c.sample_id ASC",
            "bpm", "c.bpm ASC NULLS LAST, c.sample_id ASC",
            "downloads", "download_count DESC, c.upload_date DESC, c.sample_id ASC",
            "rating", "average_rating DESC NULLS LAST, c.upload_date DESC, c.sample_id ASC");

    private static final int MAX_LIMIT = 200;
    private static final int DEFAULT_LIMIT = 50;

    private final SampleRepository repository;
    private final AudioStorage storage;

    public SampleService(SampleRepository repository, AudioStorage storage) {
        this.repository = repository;
        this.storage = storage;
    }

    public SamplePage list(Map<String, String> params) {
        SampleRepository.CatalogQuery query = toQuery(params);
        long total = repository.count(query);
        List<SampleRepository.SampleRow> rows = repository.search(query);
        return SamplePage.of(total, query.limit(), query.offset(), rows);
    }

    public SampleDetailDto detail(long sampleId) {
        SampleRepository.SampleRow row = repository.findActive(sampleId)
                .orElseThrow(() -> ApiException.notFound(deletionMessage(sampleId)));
        return SampleDetailDto.from(row, repository.tagsFor(sampleId));
    }

    @Transactional
    public SampleDetailDto create(
            AuthPrincipal user,
            MultipartFile file,
            String name,
            Integer bpm,
            Double lengthSeconds,
            List<String> tags) {

        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Field 'file' is required and must contain audio data");
        }

        String cleanName = validateName(name);
        Integer cleanBpm = validateBpm(bpm);
        String format = formatOf(file);
        BigDecimal length = resolveLength(file, format, lengthSeconds);
        List<String> cleanTags = validateTags(tags);

        String storageKey = UUID.randomUUID() + "." + format;
        // Register before copying so a failed copy also gets cleaned up on rollback.
        // Completion runs after the transaction ends, including commit-time failures.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        storage.delete(storageKey);
                    } catch (RuntimeException ex) {
                        log.error("Could not clean up rolled-back upload {}", storageKey, ex);
                    }
                } else if (status == STATUS_UNKNOWN) {
                    // Keep the audio: the database may have committed despite the error.
                    log.error("Upload transaction outcome unknown; retained audio {} for reconciliation", storageKey);
                }
            }
        });
        storage.save(storageKey, file);

        long sampleId = repository.insert(user.userId(), cleanName, length, cleanBpm, format, storageKey);
        if (!cleanTags.isEmpty()) {
            repository.attachTags(sampleId, cleanTags);
        }

        return detail(sampleId);
    }

    @Transactional
    public SampleDetailDto update(AuthPrincipal user, long sampleId, EditSampleRequest request) {
        requireWritable(user, sampleId);

        String name = request.name() == null ? null : validateName(request.name());
        Double length = request.lengthSeconds();
        Integer bpm = request.bpm();

        BigDecimal cleanLength = length == null ? null : validateLength(BigDecimal.valueOf(length));
        Integer cleanBpm = validateBpm(bpm);

        if (name == null && cleanLength == null && cleanBpm == null) {
            throw ApiException.badRequest("Provide at least one of: name, length_seconds, bpm");
        }

        int updated = repository.updateMetadata(sampleId, name, cleanLength, cleanBpm);
        if (updated == 0) {
            throw ApiException.notFound(deletionMessage(sampleId));
        }
        return detail(sampleId);
    }

    /** Soft delete delegated to the database function, which enforces owner/admin rules. */
    public void softDelete(AuthPrincipal user, long sampleId) {
        repository.softDelete(sampleId, user.userId());
    }

    @Transactional
    public DownloadResponse download(AuthPrincipal user, long sampleId) {
        SampleRepository.SampleRow row = repository.findAny(sampleId)
                .orElseThrow(() -> ApiException.notFound("Sample " + sampleId + " does not exist"));

        if (!storage.exists(row.storageKey())) {
            throw ApiException.notFound("Audio file for sample " + sampleId + " is missing from storage");
        }

        // Downloads of archived samples are refused by the database trigger trg_block_deleted_sample_download.
        repository.recordDownload(user.userId(), sampleId);

        try {
            return new DownloadResponse(
                    storage.resolve(row.storageKey()),
                    storage.size(row.storageKey()),
                    contentType(row.fileFormat()),
                    downloadFilename(row.name(), row.fileFormat()),
                    SampleDto.from(row));
        } catch (IOException ex) {
            throw ApiException.internal("Could not read audio file for sample " + sampleId);
        }
    }

    @Transactional
    public SampleDetailDto attachTags(AuthPrincipal user, long sampleId, List<String> tags) {
        requireWritable(user, sampleId);
        repository.attachTags(sampleId, validateTags(tags));
        return detail(sampleId);
    }

    @Transactional
    public SampleDetailDto detachTag(AuthPrincipal user, long sampleId, String tagName) {
        requireWritable(user, sampleId);
        String clean = validateTag(tagName);
        if (!repository.tagExists(clean)) {
            throw ApiException.notFound("Tag '" + clean + "' does not exist");
        }
        if (repository.detachTag(sampleId, clean) == 0) {
            throw ApiException.notFound("Tag '" + clean + "' is not attached to sample " + sampleId);
        }
        return detail(sampleId);
    }

    /**
     * Rating insert relies on the database: the block_deleted_sample_rating trigger rejects
     * deleted samples and the primary key rejects a second rating from the same user.
     */
    @Transactional
    public SampleDetailDto rate(AuthPrincipal user, long sampleId, Integer rating) {
        if (rating == null) {
            throw ApiException.badRequest("Field 'rating' is required");
        }
        if (rating < 1 || rating > 5) {
            throw ApiException.badRequest("Field 'rating' must be between 1 and 5");
        }
        repository.insertRating(user.userId(), sampleId, rating);
        return detail(sampleId);
    }

    private void requireWritable(AuthPrincipal user, long sampleId) {
        long ownerId = repository.ownerId(sampleId);
        if (repository.isDeleted(sampleId)) {
            throw ApiException.notFound("Sample " + sampleId + " is deleted");
        }
        if (!user.isAdmin() && ownerId != user.userId()) {
            throw ApiException.forbidden("Only the sample owner or an admin can modify sample " + sampleId);
        }
    }

    private String deletionMessage(long sampleId) {
        return repository.findAny(sampleId).isPresent()
                ? "Sample " + sampleId + " is deleted"
                : "Sample " + sampleId + " does not exist";
    }

    private SampleRepository.CatalogQuery toQuery(Map<String, String> params) {
        String name = blankToNull(params.get("name"));
        Integer bpmMin = integerParam(params, "bpm_min");
        Integer bpmMax = integerParam(params, "bpm_max");
        if (bpmMin != null && bpmMax != null && bpmMin > bpmMax) {
            throw ApiException.badRequest("Query parameter 'bpm_min' must not be greater than 'bpm_max'");
        }

        OffsetDateTime from = dateParam(params, "date_from");
        OffsetDateTime to = dateParam(params, "date_to");
        if (from != null && to != null && from.isAfter(to)) {
            throw ApiException.badRequest("Query parameter 'date_from' must not be later than 'date_to'");
        }

        String sort = blankToNull(params.get("sort"));
        String orderClause = sort == null ? SORTS.get("recent") : SORTS.get(sort.toLowerCase(Locale.ROOT));
        if (orderClause == null) {
            throw ApiException.badRequest("Query parameter 'sort' must be one of: " + String.join(", ", SORTS.keySet()));
        }

        int limit = integerParam(params, "limit") == null ? DEFAULT_LIMIT : integerParam(params, "limit");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw ApiException.badRequest("Query parameter 'limit' must be between 1 and " + MAX_LIMIT);
        }
        int offset = integerParam(params, "offset") == null ? 0 : integerParam(params, "offset");
        if (offset < 0) {
            throw ApiException.badRequest("Query parameter 'offset' must not be negative");
        }

        return new SampleRepository.CatalogQuery(
                name == null ? null : likePattern(name),
                bpmMin,
                bpmMax,
                blankToNull(params.get("tag")),
                blankToNull(params.get("owner")),
                from,
                to,
                orderClause,
                limit,
                offset);
    }

    private Integer integerParam(Map<String, String> params, String key) {
        String raw = blankToNull(params.get(key));
        if (raw == null) {
            return null;
        }
        try {
            return Integer.valueOf(raw);
        } catch (NumberFormatException ex) {
            throw ApiException.badRequest("Query parameter '" + key + "' must be an integer");
        }
    }

    private OffsetDateTime dateParam(Map<String, String> params, String key) {
        String raw = blankToNull(params.get(key));
        if (raw == null) {
            return null;
        }
        try {
            if (raw.length() <= 10) {
                return LocalDate.parse(raw).atStartOfDay(ZoneOffset.UTC).toOffsetDateTime();
            }
            return LocalDateTime.parse(raw).atZone(ZoneOffset.UTC).toOffsetDateTime();
        } catch (java.time.DateTimeException ex) {
            throw ApiException.badRequest(
                    "Query parameter '" + key + "' must be an ISO date (YYYY-MM-DD) or date-time (YYYY-MM-DDTHH:MM:SS)");
        }
    }

    /** Escapes LIKE wildcards so a search term matches literally. */
    private String likePattern(String value) {
        return "%" + value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    private String validateName(String name) {
        String clean = blankToNull(name);
        if (clean == null) {
            throw ApiException.badRequest("Field 'name' must be a non-empty string");
        }
        if (clean.length() > 100) {
            throw ApiException.badRequest("Field 'name' must be at most 100 characters");
        }
        return clean;
    }

    private Integer validateBpm(Integer bpm) {
        if (bpm == null) {
            return null;
        }
        if (bpm < 50 || bpm > 300) {
            throw ApiException.badRequest("Field 'bpm' must be between 50 and 300");
        }
        return bpm;
    }

    private BigDecimal validateLength(BigDecimal length) {
        if (length.compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiException.badRequest("Field 'length_seconds' must be greater than 0");
        }
        return length;
    }

    private String formatOf(MultipartFile file) {
        String filename = file.getOriginalFilename();
        int dot = filename == null ? -1 : filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            throw ApiException.badRequest("Upload filename must carry an extension: " + String.join(", ", FORMATS));
        }
        String extension = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!FORMATS.contains(extension)) {
            throw ApiException.badRequest("Unsupported audio format '" + extension + "' — allowed: " + String.join(", ", FORMATS));
        }
        return extension;
    }

    private BigDecimal resolveLength(MultipartFile file, String format, Double explicitLength) {
        if (explicitLength != null) {
            return validateLength(BigDecimal.valueOf(explicitLength));
        }
        if (!format.equals("wav")) {
            throw ApiException.badRequest(
                    "Field 'length_seconds' is required for format '" + format + "' — duration is only derivable from WAV headers");
        }
        try {
            return AudioDuration.wavDurationSeconds(file.getBytes())
                    .orElseThrow(() -> ApiException.badRequest("Uploaded WAV file has no readable RIFF header"));
        } catch (IOException ex) {
            throw ApiException.badRequest("Uploaded WAV file could not be read");
        }
    }

    private List<String> validateTags(List<String> tags) {
        if (tags == null || tags.isEmpty()) {
            return List.of();
        }
        List<String> cleaned = new ArrayList<>();
        for (String raw : tags) {
            String tag = validateTag(raw);
            if (!cleaned.contains(tag.toLowerCase(Locale.ROOT))) {
                cleaned.add(tag);
            }
        }
        return cleaned;
    }

    private String validateTag(String raw) {
        String clean = blankToNull(raw);
        if (clean == null) {
            throw ApiException.badRequest("Tag name must be a non-empty string");
        }
        if (clean.length() > 40) {
            throw ApiException.badRequest("Tag name must be at most 40 characters");
        }
        return clean;
    }

    /** Splits a comma-separated form field into individual tag names. */
    public static List<String> splitTags(String rawTags) {
        if (rawTags == null || rawTags.isBlank()) {
            return List.of();
        }
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        for (String part : rawTags.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                tags.add(trimmed);
            }
        }
        return new ArrayList<>(tags);
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String contentType(String format) {
        return switch (format) {
            case "wav" -> "audio/wav";
            case "mp3" -> "audio/mpeg";
            case "flac" -> "audio/flac";
            case "ogg" -> "audio/ogg";
            default -> "application/octet-stream";
        };
    }

    private String downloadFilename(String name, String format) {
        String sanitized = name.replaceAll("[^A-Za-z0-9._-]", "_");
        return sanitized + "." + format;
    }
}
