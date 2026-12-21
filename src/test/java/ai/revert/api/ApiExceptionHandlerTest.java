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
    @Test void connectorFailureWarnsThatExternalOutcomeMayBeUncertain() {
        var response = handler.connectorFailure(new org.springframework.web.client.RestClientException("private provider detail"));
        assertEquals(502, response.getStatusCode().value());
        assertEquals("CONNECTOR_FAILURE", response.getBody().code());
        assertTrue(response.getBody().message().contains("state may be uncertain"));
        assertFalse(response.getBody().message().contains("private provider detail"));
    }

    @Test void persistenceFailureWarnsActionMayHaveOccurredBeforeCommit() {
        var response = handler.persistenceFailure(new org.springframework.dao.DataAccessResourceFailureException("database offline"));
        assertEquals(503, response.getStatusCode().value());
        assertEquals("PERSISTENCE_FAILURE", response.getBody().code());
        assertTrue(response.getBody().message().contains("may already have occurred"));
    }

    @Test void idempotencyPayloadMismatchMapsToConflictNotStorageUnavailable() {
        var response = handler.idempotencyConflict(
                new ai.revert.persistence.IdempotencyConflictException("internal details"));
        assertEquals(409, response.getStatusCode().value());
        assertEquals("IDEMPOTENCY_CONFLICT", response.getBody().code());
        assertTrue(response.getBody().message().contains("Use a new key"));
    }

}