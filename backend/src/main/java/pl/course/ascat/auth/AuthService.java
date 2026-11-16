package pl.course.ascat.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import pl.course.ascat.security.JwtService;
import pl.course.ascat.user.UserRepository;
import pl.course.ascat.web.ApiException;

/** Registration and login; passwords are BCrypt hashes, successful logins are recorded in login_events. */
@Service
public class AuthService {

    private static final String DEFAULT_ROLE = "user";

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    public AuthService(UserRepository users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
    }

    public UserDto register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim();

        long userId = users.insert(username, email, encoder.encode(request.password()), DEFAULT_ROLE);
        return users.findById(userId)
                .map(UserDto::from)
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Registered account could not be read back"));
    }

    public AuthResponse login(LoginRequest request) {
        UserRepository.UserRow user = users.findByUsername(request.username().trim())
                .orElseThrow(() -> ApiException.unauthorized("Invalid username or password"));

        if (!encoder.matches(request.password(), user.passwordHash())) {
            throw ApiException.unauthorized("Invalid username or password");
        }
        if (!user.active()) {
            throw ApiException.forbidden("Account is deactivated");
        }

        users.recordLogin(user.id());
        return AuthResponse.bearer(jwt.issue(user.id(), user.username(), user.role()), jwt.expiresAt(), UserDto.from(user));
    }
}
