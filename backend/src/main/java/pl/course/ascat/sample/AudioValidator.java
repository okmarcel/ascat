package pl.course.ascat.sample;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import pl.course.ascat.web.ApiException;

/** Probes and fully decodes an upload; duration comes from decoded audio, never form metadata. */
@Component
public class AudioValidator {
    private static final Logger log = LoggerFactory.getLogger(AudioValidator.class);
    private static final long MAX_BYTES = 25L * 1024 * 1024;
    private static final BigDecimal MAX_SECONDS = new BigDecimal("999999.999999");
    private final String probe;
    private final String decoder;
    private final ObjectMapper mapper;

    public AudioValidator(@Value("${ascat.audio.ffprobe:ffprobe}") String probe,
                          @Value("${ascat.audio.ffmpeg:ffmpeg}") String decoder, ObjectMapper mapper) {
        this.probe = probe;
        this.decoder = decoder;
        this.mapper = mapper;
    }

    public BigDecimal validate(MultipartFile upload, String format) {
        if (!SampleService.FORMATS.contains(format) || upload.isEmpty() || upload.getSize() > MAX_BYTES) {
            throw ApiException.badRequest("Upload must contain supported audio of at most 25 MB");
        }
        Path directory = null;
        try {
            directory = Files.createTempDirectory("ascat-audio-");
            Path input = directory.resolve("upload");
            try (var stream = upload.getInputStream()) {
                Files.copy(stream, input);
            }
            // Force a supported demuxer, rather than auto-detecting playlists that
            // could reference network URLs or other local files.
            String metadata = run(List.of(probe, "-v", "error", "-protocol_whitelist", "file",
                    "-f", format, "-i", input.toString(), "-show_entries", "stream=codec_type",
                    "-of", "json"), directory);
            var streams = mapper.readTree(metadata).path("streams");
            if (!streams.isArray() || streams.size() != 1
                    || !"audio".equals(streams.get(0).path("codec_type").asText())) {
                throw invalidAudio();
            }
            String progress = run(List.of(decoder, "-nostdin", "-v", "error", "-xerror",
                    "-err_detect", "explode", "-protocol_whitelist", "file", "-f", format,
                    "-i", input.toString(), "-map", "0:a:0", "-vn", "-sn", "-dn",
                    "-af", "asetpts=N/SR/TB",
                    "-progress", "pipe:1", "-nostats", "-f", "null", "-"), directory);
            BigDecimal seconds = BigDecimal.ZERO;
            for (String line : progress.split("\n")) {
                if (line.startsWith("out_time_us=")) {
                    seconds = new BigDecimal(line.substring("out_time_us=".length()).trim())
                            .movePointLeft(6).setScale(6, RoundingMode.HALF_UP);
                }
            }
            if (!progress.contains("progress=end") || seconds.signum() <= 0 || seconds.compareTo(MAX_SECONDS) > 0) {
                throw invalidAudio();
            }
            return seconds;
        } catch (IOException ex) {
            log.error("Audio validation I/O failure", ex);
            throw ApiException.internal("Audio validation is unavailable");
        } catch (NumberFormatException ex) {
            throw invalidAudio();
        } finally {
            if (directory != null) {
                for (String name : List.of("upload", "stdout", "stderr")) {
                    try { Files.deleteIfExists(directory.resolve(name)); }
                    catch (IOException ex) { log.warn("Could not clean up audio validation file", ex); }
                }
                try { Files.deleteIfExists(directory); }
                catch (IOException ex) { log.warn("Could not clean up audio validation directory", ex); }
            }
        }
    }

    private String run(List<String> command, Path directory) throws IOException {
        Path output = directory.resolve("stdout");
        Path errors = directory.resolve("stderr");
        Process process = new ProcessBuilder(new ArrayList<>(command))
                .redirectOutput(output.toFile()).redirectError(errors.toFile()).start();
        try {
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                throw ApiException.badRequest("Audio validation exceeded the 30-second processing limit");
            }
            if (process.exitValue() != 0 || Files.size(errors) > 0 || Files.size(output) > 65536) {
                throw invalidAudio();
            }
            return Files.readString(output);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw ApiException.internal("Audio validation was interrupted");
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                try { process.waitFor(5, TimeUnit.SECONDS); }
                catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            }
        }
    }

    /** A small tolerance accommodates rounded client metadata; the measured value is always stored. */
    public static void checkSuppliedDuration(Double supplied, BigDecimal measured) {
        if (supplied != null && (!Double.isFinite(supplied) || supplied <= 0
                || BigDecimal.valueOf(supplied).subtract(measured).abs().compareTo(new BigDecimal("0.1")) > 0)) {
            throw ApiException.badRequest("length_seconds must match the measured audio duration (within 0.1 seconds)");
        }
    }

    private static ApiException invalidAudio() {
        return ApiException.badRequest("Upload must be a complete, decodable audio file matching its extension, with one audio stream");
    }
}
