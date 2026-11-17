package pl.course.ascat.sample;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import pl.course.ascat.AscatProperties;
import pl.course.ascat.security.AuthPrincipal;

/** Exercises the Spring transaction interceptor and real file storage without a live database. */
class SampleUploadTransactionTest {
    @TempDir
    Path directory;

    private SampleRepository repository;
    private Connection connection;
    private SampleService service;
    private String storageKey;

    @BeforeEach
    void setUp() throws Exception {
        repository = mock(SampleRepository.class);
        connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(true);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        AudioStorage storage = new AudioStorage(new AscatProperties(
                null, new AscatProperties.Storage(directory.toString()), null));
        AudioValidator validator = mock(AudioValidator.class);
        when(validator.validate(any(), anyString())).thenReturn(BigDecimal.ONE);
        ProxyFactory proxy = new ProxyFactory(new SampleService(repository, storage, validator));
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(new DataSourceTransactionManager(dataSource));
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        interceptor.afterPropertiesSet();
        proxy.addAdvice(interceptor);
        service = (SampleService) proxy.getProxy();

        when(repository.insert(anyLong(), anyString(), any(), any(), anyString(), anyString()))
                .thenAnswer(invocation -> {
                    assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
                    storageKey = invocation.getArgument(5);
                    assertTrue(Files.exists(directory.resolve(storageKey)));
                    return 42L;
                });
        when(repository.findActive(42L)).thenAnswer(invocation -> Optional.of(
                new SampleRepository.SampleRow(42, "Kick", BigDecimal.ONE, null, "wav",
                        Instant.now(), storageKey, 1, "owner", 0, 0, null)));
        when(repository.tagsFor(42L)).thenReturn(List.of("drums"));
    }

    private SampleDetailDto upload() {
        return service.create(new AuthPrincipal(1, "owner", "user"),
                new MockMultipartFile("file", "kick.wav", "audio/wav", new byte[] {1, 2, 3}),
                "Kick", null, 1.0, List.of("drums"));
    }

    @Test
    void successfulUploadCommitsAndRetainsAudio() throws Exception {
        assertEquals(42, upload().id());
        verify(repository).attachTags(42L, List.of("drums"));
        verify(connection).commit();
        verify(connection, never()).rollback();
        assertTrue(Files.exists(directory.resolve(storageKey)));
    }

    @Test
    void tagFailureRollsBackAndRemovesAudio() throws Exception {
        var failure = new DataIntegrityViolationException("tag attachment failed");
        doThrow(failure).when(repository).attachTags(anyLong(), anyList());

        assertSame(failure, assertThrows(DataIntegrityViolationException.class, this::upload));

        verify(connection).rollback();
        verify(connection, never()).commit();
        assertFalse(Files.exists(directory.resolve(storageKey)));
    }

    @Test
    void responseReadFailureAlsoRollsBackAndRemovesAudio() throws Exception {
        when(repository.tagsFor(42L)).thenThrow(new IllegalStateException("read failed"));

        assertThrows(IllegalStateException.class, this::upload);

        verify(connection).rollback();
        assertFalse(Files.exists(directory.resolve(storageKey)));
    }

    @Test
    void unknownCommitOutcomeRetainsAudio() throws Exception {
        doThrow(new SQLException("connection lost during commit")).when(connection).commit();

        assertThrows(org.springframework.transaction.TransactionSystemException.class, this::upload);

        assertTrue(Files.exists(directory.resolve(storageKey)));
    }

    @Test
    void cleanupFailurePreservesOriginalException() throws Exception {
        var failure = new DataIntegrityViolationException("tag attachment failed");
        doAnswer(invocation -> {
            // A nonempty directory makes deletion fail on every supported filesystem.
            Path audio = directory.resolve(storageKey);
            Files.delete(audio);
            Files.createDirectory(audio);
            Files.writeString(audio.resolve("blocker"), "block deletion");
            throw failure;
        }).when(repository).attachTags(anyLong(), anyList());

        assertSame(failure, assertThrows(DataIntegrityViolationException.class, this::upload));
        verify(connection).rollback();
    }
}
