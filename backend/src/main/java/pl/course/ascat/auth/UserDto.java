package pl.course.ascat.auth;

import java.time.Instant;

import pl.course.ascat.user.UserRepository;

/** Public view of an account; the password hash never leaves the repository. */
public record UserDto(long id, String username, String email, String role, boolean active) {

    public static UserDto from(UserRepository.UserRow row) {
        return new UserDto(row.id(), row.username(), row.email(), row.role(), row.active());
    }
}
