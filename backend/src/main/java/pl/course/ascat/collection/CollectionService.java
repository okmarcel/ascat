package pl.course.ascat.collection;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pl.course.ascat.sample.SampleDto;
import pl.course.ascat.sample.SampleRepository;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.web.ApiException;

/** Collections are private to their owner; admins may inspect but not modify other users' collections. */
@Service
public class CollectionService {

    private final CollectionRepository collections;
    private final SampleRepository samples;

    public CollectionService(CollectionRepository collections, SampleRepository samples) {
        this.collections = collections;
        this.samples = samples;
    }

    public record CollectionDto(long id, String name, long ownerId, int sampleCount) {
    }

    public List<CollectionDto> listMine(AuthPrincipal caller) {
        return collections.listForOwner(caller.userId()).stream()
                .map(row -> new CollectionDto(row.id(), row.name(), row.ownerId(), collections.sampleCount(row.id())))
                .toList();
    }

    public CollectionDto create(AuthPrincipal caller, String name) {
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.contains("  ")) {
            throw ApiException.badRequest("Collection name must contain at least one non-space character");
        }
        long id = collections.insert(clean, caller.userId());
        return new CollectionDto(id, clean, caller.userId(), 0);
    }

    public void delete(AuthPrincipal caller, long collectionId) {
        CollectionRepository.CollectionRow row = ownedCollection(caller, collectionId);
        if (collections.delete(row.id()) == 0) {
            throw ApiException.notFound("Collection " + collectionId + " does not exist");
        }
    }

    public List<SampleDto> samplesIn(AuthPrincipal caller, long collectionId) {
        CollectionRepository.CollectionRow row = collections.findById(collectionId)
                .orElseThrow(() -> ApiException.notFound("Collection " + collectionId + " does not exist"));
        if (!caller.isAdmin() && row.ownerId() != caller.userId()) {
            throw ApiException.forbidden("Collection " + collectionId + " belongs to another user");
        }
        return samples.listInCollection(collectionId);
    }

    @Transactional
    public void attach(AuthPrincipal caller, long collectionId, long sampleId) {
        ownedCollection(caller, collectionId);
        if (samples.findAny(sampleId).isEmpty()) {
            throw ApiException.notFound("Sample " + sampleId + " does not exist");
        }
        if (samples.isDeleted(sampleId)) {
            throw ApiException.conflict("Sample " + sampleId + " is deleted - cannot add it to a collection");
        }
        if (collections.containsSample(collectionId, sampleId)) {
            throw ApiException.conflict("Sample is already in this collection");
        }
        collections.attachSample(collectionId, sampleId);
    }

    public void detach(AuthPrincipal caller, long collectionId, long sampleId) {
        ownedCollection(caller, collectionId);
        if (collections.detachSample(collectionId, sampleId) == 0) {
            throw ApiException.notFound("Sample " + sampleId + " is not in collection " + collectionId);
        }
    }

    private CollectionRepository.CollectionRow ownedCollection(AuthPrincipal caller, long collectionId) {
        CollectionRepository.CollectionRow row = collections.findById(collectionId)
                .orElseThrow(() -> ApiException.notFound("Collection " + collectionId + " does not exist"));
        if (row.ownerId() != caller.userId()) {
            throw ApiException.forbidden("Collection " + collectionId + " belongs to another user");
        }
        return row;
    }
}
