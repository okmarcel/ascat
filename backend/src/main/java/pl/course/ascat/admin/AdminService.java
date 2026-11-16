package pl.course.ascat.admin;

import java.util.List;

import org.springframework.stereotype.Service;

import pl.course.ascat.auth.UserDto;
import pl.course.ascat.sample.AudioStorage;
import pl.course.ascat.sample.SampleRepository;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.user.UserRepository;
import pl.course.ascat.web.ApiException;

/** Admin operations over archived samples and user accounts. */
@Service
public class AdminService {

    private final AdminRepository admin;
    private final SampleRepository samples;
    private final UserRepository users;
    private final AudioStorage storage;

    public AdminService(AdminRepository admin, SampleRepository samples, UserRepository users, AudioStorage storage) {
        this.admin = admin;
        this.samples = samples;
        this.users = users;
        this.storage = storage;
    }

    public List<AdminRepository.DeletedRow> deletedSamples() {
        return admin.deletedSamples();
    }

    public List<AdminRepository.UserOverviewRow> users() {
        return admin.usersOverview();
    }

    /** Restore is delegated to restore_sample(); its RAISE errors become readable HTTP responses. */
    public void restore(AuthPrincipal adminPrincipal, long sampleId) {
        if (samples.findAny(sampleId).isEmpty()) {
            throw ApiException.notFound("Sample " + sampleId + " does not exist");
        }
        admin.restore(sampleId, adminPrincipal.userId());
    }

    /** Permanent deletion is only allowed for samples that are already archived. */
    public void hardDelete(AuthPrincipal adminPrincipal, long sampleId) {
        SampleRepository.SampleRow row = samples.findAny(sampleId)
                .orElseThrow(() -> ApiException.notFound("Sample " + sampleId + " does not exist"));
        if (!samples.isDeleted(sampleId)) {
            throw ApiException.conflict("Sample " + sampleId + " is still active - soft-delete it before permanent deletion");
        }
        samples.hardDelete(sampleId);
        storage.delete(row.storageKey());
    }

    public UserDto setActive(AuthPrincipal adminPrincipal, long userId, boolean active) {
        UserRepository.UserRow row = users.findById(userId)
                .orElseThrow(() -> ApiException.notFound("User " + userId + " does not exist"));
        if (row.id() == adminPrincipal.userId() && !active) {
            throw ApiException.badRequest("An administrator cannot deactivate their own account");
        }
        users.setActive(userId, active);
        return UserDto.from(users.findById(userId).orElseThrow());
    }
}
