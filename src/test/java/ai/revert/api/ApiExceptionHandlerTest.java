package ai.revert.api;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ApiExceptionHandlerTest {
    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test void invalidActionRequestMapsToBadRequestWithoutStackTrace() {
        var response = handler.badRequest(new IllegalArgumentException("target required"));
        assertEquals(400, response.getStatusCode().value());
        assertEquals("BAD_REQUEST", response.getBody().code());
        assertEquals("target required", response.getBody().message());
    }

    @Test void invalidLifecycleTransitionMapsToConflict() {
        var response = handler.conflict(new IllegalStateException("approval is no longer pending"));
        assertEquals(409, response.getStatusCode().value());
        assertEquals("CONFLICT", response.getBody().code());
    }
}