package pl.course.ascat.sample;

import jakarta.validation.constraints.NotEmpty;

public record TagAttachRequest(@NotEmpty java.util.List<String> tags) {
}
