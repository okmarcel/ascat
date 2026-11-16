package pl.course.ascat.sample;

import java.nio.file.Path;

/** Audio file to stream back after the download event has been recorded. */
public record DownloadResponse(Path file, long size, String contentType, String filename, SampleDto sample) {
}
