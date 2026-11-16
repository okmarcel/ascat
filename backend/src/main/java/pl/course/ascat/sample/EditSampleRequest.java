package pl.course.ascat.sample;

/** Metadata edit payload; omitted fields keep their current values. */
public record EditSampleRequest(String name, Double lengthSeconds, Integer bpm) {
}
