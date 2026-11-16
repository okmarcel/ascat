package pl.course.ascat.security;

/** Authenticated caller resolved from a validated JWT. */
public record AuthPrincipal(long userId, String username, String role) {

    public boolean isAdmin() {
        return "admin".equalsIgnoreCase(role);
    }
}
