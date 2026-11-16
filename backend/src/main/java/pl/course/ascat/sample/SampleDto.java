package pl.course.ascat.sample;

import java.math.BigDecimal;
import java.time.Instant;

public record SampleDto(
        long id,
        String name,
        BigDecimal lengthSeconds,
        Integer bpm,
        String fileFormat,
        Instant uploadDate,
        long ownerId,
        String owner,
        long downloadCount,
        long ratingCount,
        BigDecimal averageRating) {

    public static SampleDto from(SampleRepository.SampleRow row) {
        return new SampleDto(
                row.id(), row.name(), row.lengthSeconds(), row.bpm(), row.fileFormat(),
                row.uploadDate(), row.ownerId(), row.owner(),
                row.downloadCount(), row.ratingCount(), row.averageRating());
    }
}
