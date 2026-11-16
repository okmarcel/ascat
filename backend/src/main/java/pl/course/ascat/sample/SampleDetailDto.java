package pl.course.ascat.sample;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record SampleDetailDto(
        long id,
        String name,
        BigDecimal lengthSeconds,
        Integer bpm,
        String fileFormat,
        Instant uploadDate,
        long ownerId,
        String owner,
        String storageKey,
        List<String> tags,
        long downloadCount,
        long ratingCount,
        BigDecimal averageRating) {

    public static SampleDetailDto from(SampleRepository.SampleRow row, List<String> tags) {
        return new SampleDetailDto(
                row.id(), row.name(), row.lengthSeconds(), row.bpm(), row.fileFormat(),
                row.uploadDate(), row.ownerId(), row.owner(), row.storageKey(), tags,
                row.downloadCount(), row.ratingCount(), row.averageRating());
    }
}
