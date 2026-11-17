package pl.course.ascat.sample;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.web.ApiException;

/** Requires FFmpeg/ffprobe on PATH, matching the backend runtime requirement. */
class AudioValidatorTest {
    private final AudioValidator validator = new AudioValidator("ffprobe", "ffmpeg", new ObjectMapper());
    private MockMultipartFile audio(String format) throws Exception {
        try (var input = getClass().getResourceAsStream("/audio/tone." + format)) {
            assertNotNull(input);
            return new MockMultipartFile("file", "tone." + format, "audio/" + format, input.readAllBytes());
        }
    }
    @ParameterizedTest @ValueSource(strings = {"wav", "mp3", "flac", "ogg"})
    void decodesEverySupportedFormatAndMeasuresDuration(String format) throws Exception {
        BigDecimal seconds = validator.validate(audio(format), format);
        assertEquals(0.25, seconds.doubleValue(), 0.02);
    }
    @ParameterizedTest @ValueSource(strings = {"wav", "mp3", "flac", "ogg"})
    void rejectsNonAudioDespiteFilenameAndMimeType(String format) {
        var file = new MockMultipartFile("file", "fake." + format, "audio/" + format,
                "this is not audio".getBytes(StandardCharsets.UTF_8));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
                () -> validator.validate(file, format)).status());
    }
    @ParameterizedTest @ValueSource(strings = {"mp3", "flac", "ogg"})
    void rejectsWrongExtension(String format) throws Exception {
        var wav = audio("wav");
        assertThrows(ApiException.class, () -> validator.validate(wav, format));
    }
    @Test void rejectsTruncatedWav() throws Exception {
        byte[] bytes = audio("wav").getBytes();
        var truncated = new MockMultipartFile("file", "tone.wav", "audio/wav",
                Arrays.copyOf(bytes, bytes.length / 2));
        assertThrows(ApiException.class, () -> validator.validate(truncated, "wav"));
    }
    @ParameterizedTest @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, -1, 0, 99})
    void rejectsInvalidOrForgedDuration(double supplied) {
        assertThrows(ApiException.class, () -> AudioValidator.checkSuppliedDuration(supplied, new BigDecimal("0.25")));
    }
    @Test void acceptsOmittedAndRoundedClientDuration() {
        AudioValidator.checkSuppliedDuration(null, new BigDecimal("0.25"));
        AudioValidator.checkSuppliedDuration(0.3, new BigDecimal("0.25"));
    }
    @Test void explicitDurationCannotBypassContentValidation() {
        var repository = mock(SampleRepository.class);
        var storage = mock(AudioStorage.class);
        var service = new SampleService(repository, storage, validator);
        var file = new MockMultipartFile("file", "fake.wav", "audio/wav", new byte[] {1, 2, 3});
        assertThrows(ApiException.class, () -> service.create(new AuthPrincipal(1, "owner", "user"),
                file, "Fake", null, 0.25, List.of()));
        verifyNoInteractions(storage, repository);
    }
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void uploadStoresMeasuredDurationWithOmittedOrRoundedClientValue(boolean supplied) throws Exception {
        var repository = mock(SampleRepository.class);
        var row = mock(SampleRepository.SampleRow.class);
        when(repository.insert(anyLong(), anyString(), any(), any(), anyString(), anyString())).thenReturn(42L);
        when(repository.findActive(42)).thenReturn(Optional.of(row));
        var service = new SampleService(repository, mock(AudioStorage.class), validator);
        // Unit-test the data passed to persistence; transaction completion has separate coverage.
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.create(new AuthPrincipal(1, "owner", "user"), audio("wav"), "Tone", null,
                    supplied ? 0.3 : null, List.of());
            verify(repository).insert(eq(1L), eq("Tone"), eq(new BigDecimal("0.250000")),
                    isNull(), eq("wav"), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
    @Test void metadataEditCannotForgeDuration() {
        var repository = mock(SampleRepository.class);
        var row = mock(SampleRepository.SampleRow.class);
        when(row.lengthSeconds()).thenReturn(new BigDecimal("0.25"));
        when(repository.ownerId(42)).thenReturn(1L);
        when(repository.findActive(42)).thenReturn(Optional.of(row));
        var service = new SampleService(repository, mock(AudioStorage.class), validator);
        assertThrows(ApiException.class, () -> service.update(new AuthPrincipal(1, "owner", "user"),
                42, new EditSampleRequest(null, 99.0, null)));
        verify(repository, never()).updateMetadata(anyLong(), any(), any(), any());
    }
    @Test void missingDecoderIsServerFailure() throws Exception {
        var missing = new AudioValidator("/nonexistent/ascat-ffprobe", "ffmpeg", new ObjectMapper());
        var file = audio("wav");
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR,
                assertThrows(ApiException.class, () -> missing.validate(file, "wav")).status());
    }
}
