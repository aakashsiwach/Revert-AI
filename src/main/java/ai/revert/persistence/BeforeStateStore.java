package ai.revert.persistence;

import java.util.UUID;

/** Stores snapshots as encrypted opaque JSON; implementations must never log snapshot contents. */
public interface BeforeStateStore {
    String save(UUID actionRecordId, Object state);
    Object load(String reference);
}
