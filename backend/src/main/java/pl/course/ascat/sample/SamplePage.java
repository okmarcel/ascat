package pl.course.ascat.sample;

import java.util.List;

public record SamplePage(long total, int limit, int offset, List<SampleDto> items) {

    public static SamplePage of(long total, int limit, int offset, List<SampleRepository.SampleRow> rows) {
        return new SamplePage(total, limit, offset, rows.stream().map(SampleDto::from).toList());
    }
}
