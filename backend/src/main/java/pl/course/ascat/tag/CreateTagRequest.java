package pl.course.ascat.tag;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateTagRequest(
    @NotBlank(message = "Tag name must be non-empty and trimmed")
    @Size(max = 50, message = "Tag name cannot exceed 50 characters")
    String name
) {}
