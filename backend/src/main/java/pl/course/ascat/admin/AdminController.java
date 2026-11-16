package pl.course.ascat.admin;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pl.course.ascat.auth.UserDto;
import pl.course.ascat.security.AuthPrincipal;
import pl.course.ascat.security.CurrentUser;
import pl.course.ascat.web.ApiException;

/** Admin panel: every endpoint requires the admin role carried by the JWT. */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminService service;
    private final CurrentUser currentUser;

    public AdminController(AdminService service, CurrentUser currentUser) {
        this.service = service;
        this.currentUser = currentUser;
    }

    @GetMapping("/samples/deleted")
    public List<AdminRepository.DeletedRow> deletedSamples() {
        requireAdmin();
        return service.deletedSamples();
    }

    @GetMapping("/users")
    public List<AdminRepository.UserOverviewRow> users() {
        requireAdmin();
        return service.users();
    }

    @PostMapping("/samples/{id}/restore")
    public ResponseEntity<Void> restore(@PathVariable long id) {
        requireAdmin();
        service.restore(currentUser.require(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/samples/{id}")
    public ResponseEntity<Void> permanentDelete(@PathVariable long id) {
        requireAdmin();
        service.hardDelete(currentUser.require(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/deactivate")
    public UserDto deactivate(@PathVariable long id) {
        requireAdmin();
        return service.setActive(currentUser.require(), id, false);
    }

    @PostMapping("/users/{id}/activate")
    public UserDto activate(@PathVariable long id) {
        requireAdmin();
        return service.setActive(currentUser.require(), id, true);
    }

    private AuthPrincipal requireAdmin() {
        AuthPrincipal caller = currentUser.require();
        if (!caller.isAdmin()) {
            throw ApiException.forbidden("Administrator role is required for this endpoint");
        }
        return caller;
    }
}
