package ai.revert.persistence;

import org.springframework.dao.DataAccessException;

/** Client reused an idempotency key for a different action payload; not a transient storage failure. */
public class IdempotencyConflictException extends DataAccessException {
    public IdempotencyConflictException(String message) { super(message); }
}