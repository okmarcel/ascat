package pl.course.ascat.web;

import static org.junit.jupiter.api.Assertions.*;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DatabaseErrorTest {
    @Test void constraintNameComesFromStructuredMetadata() {
        var error = new PSQLException(new ServerErrorMessage(
                "SERROR\0C23505\0Mtranslated message\0nusers_username_ci_uidx\0\0"));
        var response = new GlobalExceptionHandler().handleSqlException(error);
        assertEquals(409, response.getStatusCode().value());
        assertEquals("Username is already taken", response.getBody().message());
    }
    @ParameterizedTest
    @CsvSource({"A0404,404", "A0403,403", "A0409,409", "40001,409", "40P01,409", "P0001,500"})
    void statusDependsOnCodeRatherThanMessage(String code, int status) {
        var response = new GlobalExceptionHandler().handleSqlException(
                new SQLException("arbitrary translated database message", code));
        assertEquals(status, response.getStatusCode().value());
        assertFalse(response.getBody().message().contains("arbitrary"));
    }
}
