package ai.revert.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;
import org.springframework.dao.DataAccessException;
import ai.revert.persistence.IdempotencyConflictException;

/** Maps expected client errors to safe HTTP responses without exposing stack traces. */
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiError> badRequest(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new ApiError("BAD_REQUEST", safeMessage(exception)));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiError> conflict(IllegalStateException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("CONFLICT", safeMessage(exception)));
    }

    @ExceptionHandler(RestClientException.class)
    public ResponseEntity<ApiError> connectorFailure(RestClientException exception) {
        return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(new ApiError("CONNECTOR_FAILURE",
                "Connector request failed; external state may be uncertain. Inspect target state before retry."));
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ApiError> idempotencyConflict(IdempotencyConflictException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiError("IDEMPOTENCY_CONFLICT",
                "Idempotency key was already used for a different action request. Use a new key for changed input."));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiError> persistenceFailure(DataAccessException exception) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new ApiError("PERSISTENCE_FAILURE",
                "Persistence failed; an external action may already have occurred. Reconcile target state before retry."));
    }

    private String safeMessage(RuntimeException exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? "Request could not be processed" : message;
    }

    public record ApiError(String code, String message) {}
}