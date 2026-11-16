package pl.course.ascat.security;

import java.io.IOException;
import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import pl.course.ascat.user.UserRepository;
import pl.course.ascat.web.ApiException;

/** Resolves a Bearer JWT into an authenticated principal. */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATHS = new AntPathMatcher();

    private final JwtService jwtService;
    private final UserRepository users;
    private final ObjectMapper mapper;

    public JwtAuthFilter(JwtService jwtService, UserRepository users, ObjectMapper mapper) {
        this.jwtService = jwtService;
        this.users = users;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return PATHS.match("/auth", path) || PATHS.match("/auth/**", path) || PATHS.match("/health", path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            chain.doFilter(request, response);
            return;
        }

        try {
            AuthPrincipal principal = jwtService.parse(header.substring("Bearer ".length()).trim());
            if (!users.isActive(principal.userId())) {
                throw ApiException.unauthorized("Account is deactivated");
            }

            var authentication = new UsernamePasswordAuthenticationToken(
                    principal,
                    null,
                    List.of(new SimpleGrantedAuthority("ROLE_" + principal.role().toUpperCase())));
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
            chain.doFilter(request, response);
        } catch (ApiException ex) {
            SecurityContextHolder.clearContext();
            response.setStatus(ex.status().value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            mapper.writeValue(response.getOutputStream(), java.util.Map.of(
                    "status", ex.status().value(),
                    "error", ex.status().getReasonPhrase(),
                    "message", ex.getMessage(),
                    "fields", List.of()));
        }
    }
}
