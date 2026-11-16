package pl.course.ascat.web;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps application and database failures to JSON responses.
 *
 * Database rules are enforced in PostgreSQL, so constraint, trigger and
 * function errors are translated here into readable, client-facing messages
 * with an appropriate HTTP status.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Pattern CONSTRAINT = Pattern.compile(
            "violates (?:unique|primary key|foreign key|check) constraint \"([^\"]+)\"");

    private static final Map<String, String> CONSTRAINT_MESSAGES = Map.ofEntries(
            Map.entry("users_username_ci_uidx", "Username is already taken"),
            Map.entry("users_email_ci_uidx", "Email is already registered"),
            Map.entry("users_username_check", "Username must be non-empty and contain no whitespace"),
            Map.entry("users_email_check", "Email format is invalid"),
            Map.entry("users_password_hash_check", "Password must be non-empty"),
            Map.entry("users_role_check", "Role must be 'user' or 'admin'"),
            Map.entry("samples_name_check", "Sample name must contain at least one non-space character"),
            Map.entry("samples_length_check", "Sample length must be greater than zero"),
            Map.entry("samples_bpm_check", "BPM must be an integer between 50 and 300"),
            Map.entry("samples_format_check", "File format must be one of wav, mp3, flac, ogg"),
            Map.entry("samples_storage_key_key", "Storage key is already used"),
            Map.entry("samples_storage_key_check", "Storage key must contain a non-space character"),
            Map.entry("samples_owner_fkey", "Sample owner does not exist"),
            Map.entry("samples_upload_date_check", "Upload date must be finite"),
            Map.entry("tags_name_check", "Tag name must be non-empty and trimmed"),
            Map.entry("tags_name_ci_uidx", "Tag name is already used"),
            Map.entry("ratings_value_check", "Rating must be an integer between 1 and 5"),
            Map.entry("ratings_user_sample_key", "You have already rated this sample"),
            Map.entry("ratings_sample_fkey", "Sample does not exist"),
            Map.entry("ratings_user_fkey", "User does not exist"),
            Map.entry("sample_tags_sample_fkey", "Sample does not exist"),
            Map.entry("sample_tags_tag_fkey", "Tag does not exist"),
            Map.entry("collection_samples_collection_fkey", "Collection does not exist"),
            Map.entry("collection_samples_sample_fkey", "Sample does not exist"),
            Map.entry("collections_name_check", "Collection name must contain at least one non-space character"),
            Map.entry("collections_owner_fkey", "Collection owner does not exist"),
            Map.entry("downloads_sample_fkey", "Sample does not exist"),
            Map.entry("downloads_user_fkey", "User does not exist"),
            Map.entry("login_events_user_fkey", "User does not exist"));

    public record FieldError(String field, String message) {
    }

    public record ErrorResponse(int status, String error, String message, List<FieldError> fields) {
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorResponse> handleApiException(ApiException ex) {
        return body(ex.status(), ex.getMessage(), List.of());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        List<FieldError> fields = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldError(error.getField(), error.getDefaultMessage()))
                .toList();
        return body(HttpStatus.BAD_REQUEST, "Request validation failed", fields);
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String message = "Query parameter '" + ex.getName() + "' has an invalid value: " + ex.getValue();
        return body(HttpStatus.BAD_REQUEST, message, List.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex) {
        return body(HttpStatus.BAD_REQUEST, "Missing required parameter: " + ex.getParameterName(), List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadableBody(HttpMessageNotReadableException ex) {
        return body(HttpStatus.BAD_REQUEST, "Request body is missing or malformed", List.of());
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException ex) {
        return body(HttpStatus.PAYLOAD_TOO_LARGE, "Uploaded file exceeds the allowed size limit", List.of());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return body(HttpStatus.FORBIDDEN, "Access denied", List.of());
    }

    @ExceptionHandler(org.springframework.dao.EmptyResultDataAccessException.class)
    public ResponseEntity<ErrorResponse> handleEmptyResult(org.springframework.dao.EmptyResultDataAccessException ex) {
        return body(HttpStatus.NOT_FOUND, "Requested record does not exist", List.of());
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ErrorResponse> handleDatabase(DataAccessException ex) {
        SQLException sql = findSqlException(ex);
        if (sql == null) {
            log.error("Database access failure without SQL cause", ex);
            return body(HttpStatus.INTERNAL_SERVER_ERROR, "Database error", List.of());
        }
        return translate(sql);
    }

    @ExceptionHandler(SQLException.class)
    public ResponseEntity<ErrorResponse> handleSqlException(SQLException ex) {
        return translate(ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex) {
        log.error("Unhandled request failure", ex);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error", List.of());
    }

    private SQLException findSqlException(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sql) {
                return sql;
            }
            if (current.getCause() == current) {
                return null;
            }
            current = current.getCause();
        }
        return null;
    }

    private ResponseEntity<ErrorResponse> translate(SQLException ex) {
        String state = ex.getSQLState();
        String raw = shorten(ex.getMessage());

        if (state == null) {
            log.error("SQL error without state: {}", raw, ex);
            return body(HttpStatus.INTERNAL_SERVER_ERROR, "Database error", List.of());
        }

        switch (state) {
            case "23505", "23514", "23502", "23503" -> {
                String constraint = constraintName(raw);
                String friendly = constraint == null ? raw : CONSTRAINT_MESSAGES.getOrDefault(constraint, raw);
                HttpStatus status = state.equals("23505") ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
                if (state.equals("23503")) {
                    status = friendly.equals("Sample does not exist") || friendly.equals("Collection does not exist")
                            || friendly.equals("User does not exist")
                            ? HttpStatus.NOT_FOUND : HttpStatus.BAD_REQUEST;
                }
                return body(status, friendly, List.of());
            }
            // Raised by PL/pgSQL functions and triggers (restore_sample, soft_delete_sample, rating/download guards).
            case "P0001" -> {
                String message = raw.replaceFirst("^ERROR:\\s*", "");
                int where = message.indexOf("Where:");
                if (where >= 0) {
                    message = message.substring(0, where).trim();
                }
                if (message.contains("is not deleted") || message.contains("already archived")) {
                    return body(HttpStatus.CONFLICT, message, List.of());
                }
                if (message.contains("not found") || message.contains("does not exist")) {
                    return body(HttpStatus.NOT_FOUND, message, List.of());
                }
                if (message.contains("not the owner") || message.contains("administrator")
                        || message.contains("not active") || message.contains("allowed for")) {
                    return body(HttpStatus.FORBIDDEN, message, List.of());
                }
                return body(HttpStatus.BAD_REQUEST, message, List.of());
            }
            case "42501" -> {
                return body(HttpStatus.FORBIDDEN, "Operation is not permitted for the database role", List.of());
            }
            case "42883" -> {
                log.error("Database function could not be resolved: {}", raw, ex);
                return body(HttpStatus.INTERNAL_SERVER_ERROR, "Database function could not be resolved: " + raw, List.of());
            }
            case "22000", "22001", "22003", "22004", "22007", "22P02" -> {
                return body(HttpStatus.BAD_REQUEST, "Invalid value sent to the database: " + raw, List.of());
            }
            default -> {
                log.error("Unexpected SQL error [{}]: {}", state, raw, ex);
                return body(HttpStatus.INTERNAL_SERVER_ERROR, "Database error", List.of());
            }
        }
    }

    private String constraintName(String raw) {
        Matcher matcher = CONSTRAINT.matcher(raw);
        return matcher.find() ? matcher.group(1) : null;
    }

    private String shorten(String message) {
        if (message == null) {
            return "Database error";
        }
        int detail = message.indexOf("Detail:");
        return detail >= 0 ? message.substring(0, detail).trim() : message.trim();
    }

    private ResponseEntity<ErrorResponse> body(HttpStatus status, String message, List<FieldError> fields) {
        return ResponseEntity.status(status)
                .body(new ErrorResponse(status.value(), status.getReasonPhrase(), message, fields));
    }
}
