package pl.course.ascat.sample;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Duration of a WAV file derived from its RIFF chunks.
 *
 * Only WAV carries the sample rate and data size in a parseable header; other
 * formats must supply length_seconds explicitly in the upload form.
 */
public final class AudioDuration {

    private AudioDuration() {
    }

    public static Optional<BigDecimal> wavDurationSeconds(byte[] bytes) {
        if (bytes.length < 12) {
            return Optional.empty();
        }
        if (!chunkId(bytes, 0).equals("RIFF") || !chunkId(bytes, 8).equals("WAVE")) {
            return Optional.empty();
        }

        long dataChunkSize = 0;
        long byteRate = 0;

        int position = 12;
        while (position + 8 <= bytes.length) {
            String id = chunkId(bytes, position);
            int declaredSize = littleEndianInt(bytes, position + 4);
            int body = position + 8;
            int size = declaredSize;
            if (size < 0 || body + size > bytes.length) {
                size = bytes.length - body;
            }

            if (id.equals("fmt ") && size >= 16) {
                int channels = littleEndianShort(bytes, body + 2);
                int sampleRate = littleEndianInt(bytes, body + 4);
                int declaredByteRate = littleEndianInt(bytes, body + 8);
                int bitsPerSample = littleEndianShort(bytes, body + 14);

                if (declaredByteRate > 0) {
                    byteRate = declaredByteRate;
                } else if (sampleRate > 0 && channels > 0 && bitsPerSample > 0) {
                    byteRate = (long) sampleRate * channels * (bitsPerSample / 8);
                }
            } else if (id.equals("data")) {
                dataChunkSize = size;
            }

            position = body + size + (size % 2);
        }

        if (dataChunkSize <= 0 || byteRate <= 0) {
            return Optional.empty();
        }
        BigDecimal seconds = BigDecimal.valueOf(dataChunkSize)
                .divide(BigDecimal.valueOf(byteRate), 6, RoundingMode.HALF_UP);
        return seconds.compareTo(BigDecimal.ZERO) > 0 ? Optional.of(seconds) : Optional.empty();
    }

    private static String chunkId(byte[] bytes, int offset) {
        return new String(bytes, offset, 4, StandardCharsets.US_ASCII);
    }

    private static int littleEndianShort(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) | ((bytes[offset + 1] & 0xFF) << 8);
    }

    private static int littleEndianInt(byte[] bytes, int offset) {
        return littleEndianShort(bytes, offset) | (littleEndianShort(bytes, offset + 2) << 16);
    }
}
