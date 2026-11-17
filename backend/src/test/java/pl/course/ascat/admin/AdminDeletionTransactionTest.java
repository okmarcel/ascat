package pl.course.ascat.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Optional;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import pl.course.ascat.AscatProperties;
import pl.course.ascat.sample.AudioStorage;
import pl.course.ascat.sample.SampleRepository;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.user.UserRepository;
import pl.course.ascat.web.ApiException;

/** Exercises transaction completion and physical cleanup without a live database. */
class AdminDeletionTransactionTest {
    @TempDir
    Path directory;

    private SampleRepository samples;
    private Connection connection;
    private AdminService service;
    private Path audio;
    private final AuthPrincipal admin = new AuthPrincipal(1, "admin", "admin");

    @BeforeEach
    void setUp() throws Exception {
        audio = Files.write(directory.resolve("sample.wav"), new byte[] {1, 2, 3});
        samples = mock(SampleRepository.class);
        when(samples.hardDelete(42)).thenReturn(Optional.of("sample.wav"));
        connection = mock(Connection.class);
        when(connection.getAutoCommit()).thenReturn(true);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        AudioStorage storage = new AudioStorage(new AscatProperties(
                null, new AscatProperties.Storage(directory.toString()), null));
        ProxyFactory proxy = new ProxyFactory(new AdminService(
                mock(AdminRepository.class), samples, mock(UserRepository.class), storage));
        TransactionInterceptor interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(new DataSourceTransactionManager(dataSource));
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        interceptor.afterPropertiesSet();
        proxy.addAdvice(interceptor);
        service = (AdminService) proxy.getProxy();
    }

    @Test
    void successfulDeletionRemovesAudioOnlyAfterCommit() throws Exception {
        doAnswer(invocation -> {
            assertTrue(Files.exists(audio), "Audio must remain until the database commits");
            return null;
        }).when(connection).commit();

        service.hardDelete(admin, 42);

        verify(connection).commit();
        assertFalse(Files.exists(audio));
        verify(samples, never()).findAny(42);
        verify(samples, never()).isDeleted(42);
    }

    @Test
    void restoredOrActiveSampleKeepsAudioAndReturnsConflict() throws Exception {
        when(samples.hardDelete(42)).thenReturn(Optional.empty());
        when(samples.findAny(42)).thenReturn(Optional.of(mock(SampleRepository.SampleRow.class)));

        ApiException failure = assertThrows(ApiException.class, () -> service.hardDelete(admin, 42));

        assertEquals(HttpStatus.CONFLICT, failure.status());
        verify(connection).rollback();
        assertTrue(Files.exists(audio));
    }

    @Test
    void missingOrAlreadyDeletedSampleKeepsAudioAndReturnsNotFound() throws Exception {
        when(samples.hardDelete(42)).thenReturn(Optional.empty());
        when(samples.findAny(42)).thenReturn(Optional.empty());

        ApiException failure = assertThrows(ApiException.class, () -> service.hardDelete(admin, 42));

        assertEquals(HttpStatus.NOT_FOUND, failure.status());
        verify(connection).rollback();
        assertTrue(Files.exists(audio));
    }

    @Test
    void databaseFailureKeepsAudio() throws Exception {
        when(samples.hardDelete(42)).thenThrow(new DataAccessResourceFailureException("delete failed"));

        assertThrows(DataAccessResourceFailureException.class, () -> service.hardDelete(admin, 42));

        verify(connection).rollback();
        assertTrue(Files.exists(audio));
    }

    @Test
    void commitFailureKeepsAudio() throws Exception {
        doThrow(new SQLException("connection lost during commit")).when(connection).commit();

        assertThrows(TransactionSystemException.class, () -> service.hardDelete(admin, 42));

        assertTrue(Files.exists(audio));
    }
}
