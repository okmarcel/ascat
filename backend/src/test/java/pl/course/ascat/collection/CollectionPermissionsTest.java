package pl.course.ascat.collection;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import pl.course.ascat.sample.SampleRepository;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.web.ApiException;

class CollectionPermissionsTest {
    private final CollectionRepository collections = mock(CollectionRepository.class);
    private final SampleRepository samples = mock(SampleRepository.class);
    private final CollectionService service = new CollectionService(collections, samples);
    @BeforeEach void setUp() {
        when(collections.findById(42)).thenReturn(Optional.of(
                new CollectionRepository.CollectionRow(42, "Private", 1)));
    }
    @ParameterizedTest @ValueSource(strings = {"user", "admin"})
    void otherUsersCannotModifyCollections(String role) {
        var caller = new AuthPrincipal(2, "other", role);
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class,
                () -> service.delete(caller, 42)).status());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class,
                () -> service.attach(caller, 42, 7)).status());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class,
                () -> service.detach(caller, 42, 7)).status());
        verify(collections, never()).delete(42);
        verify(collections, never()).attachSample(42, 7);
        verify(collections, never()).detachSample(42, 7);
    }
    @Test void adminCanInspectAnotherUsersCollection() {
        service.samplesIn(new AuthPrincipal(2, "admin", "admin"), 42);
        verify(samples).listInCollection(42);
    }
    @Test void ordinaryUserCannotInspectAnotherUsersCollection() {
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ApiException.class,
                () -> service.samplesIn(new AuthPrincipal(2, "other", "user"), 42)).status());
        verifyNoInteractions(samples);
    }
    @Test void ownerCanModifyCollection() {
        var caller = new AuthPrincipal(1, "owner", "user");
        when(samples.findAny(7)).thenReturn(Optional.of(mock(SampleRepository.SampleRow.class)));
        when(collections.detachSample(42, 7)).thenReturn(1);
        when(collections.delete(42)).thenReturn(1);
        service.attach(caller, 42, 7);
        service.detach(caller, 42, 7);
        service.delete(caller, 42);
        verify(collections).attachSample(42, 7);
        verify(collections).detachSample(42, 7);
        verify(collections).delete(42);
    }
}
