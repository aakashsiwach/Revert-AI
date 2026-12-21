package ai.revert.core;

import ai.revert.approval.ApprovalService;
import ai.revert.approval.ApprovalStatus;
import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.PolicyEngine;
import ai.revert.persistence.ActionRecordStore;
import ai.revert.persistence.BeforeStateStore;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Guarded execution with durable action/audit/snapshot storage and human approval resume. */
public class ActionExecutionService {
    private final ActionRegistry registry;
    private final PolicyEngine policy;
    private final ActionRecordStore recordStore;
    private final BeforeStateStore beforeStateStore;
    private final ApprovalService approvalService;
    private final Map<UUID, String> snapshotReferences = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> recordIds = new ConcurrentHashMap<>();
    private final Map<UUID, Object> capturedStates = new ConcurrentHashMap<>();
    private final Map<UUID, ExecutionOutcome> outcomes = new ConcurrentHashMap<>();
    private final Map<String, ExecutionOutcome> idempotencyResults = new ConcurrentHashMap<>();
    private final Map<String, String> idempotencyFingerprints = new ConcurrentHashMap<>();
    private final Map<UUID, String> requestFingerprints = new ConcurrentHashMap<>();

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy) {
        this(registry, policy, null, null, null);
    }

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore recordStore) {
        this(registry, policy, recordStore, null, null);
    }

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore recordStore, BeforeStateStore beforeStateStore) {
        this(registry, policy, recordStore, beforeStateStore, null);
    }

    public ActionExecutionService(ActionRegistry registry, PolicyEngine policy, ActionRecordStore recordStore,
                                  BeforeStateStore beforeStateStore, ApprovalService approvalService) {
        this.registry = registry;
        this.policy = policy;
        this.recordStore = recordStore;
        this.beforeStateStore = beforeStateStore;
        this.approvalService = approvalService;
    }

    public synchronized ExecutionOutcome execute(ActionRequest request) {
        ActionDefinition definition = registry.definition(request.actionDefinitionId());
        if (definition == null) throw new IllegalArgumentException("Unregistered action: " + request.actionDefinitionId());
        String scope = definition.id() + ":" + request.idempotencyKey();
        String requestFingerprint = localFingerprint(request);
        String knownRequestFingerprint = requestFingerprints.get(request.requestId());
        if (knownRequestFingerprint != null && !knownRequestFingerprint.equals(requestFingerprint))
            throw new IllegalStateException("Request ID reused with a different action payload");
        String knownFingerprint = idempotencyFingerprints.get(scope);
        if (knownFingerprint != null && !knownFingerprint.equals(requestFingerprint))
            throw new IllegalStateException("Idempotency key reused with a different request payload");
        UUID recordId = recordIds.getOrDefault(request.requestId(), request.requestId());
        ExecutionOutcome prior = idempotencyResults.get(scope);
        boolean approvedResume = false;
        if (prior != null) {
            if (recordStore != null) {
                // Even an in-memory idempotency hit must validate the durable request
                // fingerprint and map duplicate request IDs to the canonical receipt.
                recordId = recordStore.create(request, definition).id();
                recordIds.put(request.requestId(), recordId);
                idempotencyFingerprints.putIfAbsent(scope, requestFingerprint);
                requestFingerprints.putIfAbsent(request.requestId(), requestFingerprint);
            }
            ApprovalStatus approval = approvalService == null ? null : approvalService.latestStatus(recordId);
            if (approval == ApprovalStatus.APPROVED) approvedResume = true;
            else if (approval == ApprovalStatus.REJECTED || approval == ApprovalStatus.EXPIRED)
                return persistAndSave(recordId, request.requestId(), scope,
                        new ExecutionOutcome(ActionStatus.FAILED, "Human approval was " + approval.name().toLowerCase(), Map.of(), null));
            else return prior;
        }
        prior = outcomes.get(request.requestId());
        if (prior != null && !approvedResume) return prior;

        boolean existingRecord = false;
        ActionStatus existingStatus = null;
        if (recordStore != null) {
            ActionRecordStore.RecordCreation creation = recordStore.create(request, definition);
            recordId = creation.id();
            recordIds.put(request.requestId(), recordId);
            idempotencyFingerprints.putIfAbsent(scope, requestFingerprint);
            requestFingerprints.putIfAbsent(request.requestId(), requestFingerprint);
            existingRecord = !creation.created();
            if (existingRecord) {
                ExecutionOutcome persisted = recordStore.outcome(recordId);
                if (persisted != null && persisted.status() != ActionStatus.APPROVAL_PENDING)
                    return save(request.requestId(), scope, persisted);
                existingStatus = recordStore.status(recordId);
                if (existingStatus == ActionStatus.EXECUTING)
                    return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.UNKNOWN_OUTCOME,
                            "A prior process began this action but did not persist a terminal outcome. Reconcile target state before retry.", Map.of(), null));
                if (existingStatus == ActionStatus.APPROVAL_PENDING) {
                    ApprovalStatus approval = approvalService == null ? null : approvalService.latestStatus(recordId);
                    if (approval != ApprovalStatus.APPROVED) {
                        if (approval == ApprovalStatus.REJECTED || approval == ApprovalStatus.EXPIRED)
                            return persistAndSave(recordId, request.requestId(), scope,
                                    new ExecutionOutcome(ActionStatus.FAILED,
                                            "Human approval was " + approval.name().toLowerCase(), Map.of(), null));
                        var pending = approvalService == null ? null : approvalService.pending(recordId);
                        return save(request.requestId(), scope, new ExecutionOutcome(ActionStatus.APPROVAL_PENDING,
                                "Waiting for human approval", pending == null ? Map.of() :
                                Map.of("approvalId", pending.id().toString(), "approvalExpiresAt", pending.expiresAt().toString()), null));
                    }
                    approvedResume = true;
                }
            }
        }
        recordIds.put(request.requestId(), recordId);
        idempotencyFingerprints.putIfAbsent(scope, requestFingerprint);
        requestFingerprints.putIfAbsent(request.requestId(), requestFingerprint);
        UUID executionToken = UUID.randomUUID();
        boolean executionLease = false;
        if (recordStore != null) {
            executionLease = recordStore.claimExecution(recordId, executionToken, Duration.ofMinutes(30));
            if (!executionLease)
                return new ExecutionOutcome(ActionStatus.UNKNOWN_OUTCOME,
                        "Another worker is executing this action; check its receipt before retrying", Map.of(), null);
        }
        try {
            if (!approvedResume && approvalService != null)
                approvedResume = approvalService.latestStatus(recordId) == ApprovalStatus.APPROVED;
    
            PolicyEngine.PolicyResult decision = policy.evaluate(definition, request);
            if (decision.decision() == PolicyDecision.DENY) {
                if (recordStore != null) recordStore.recordPolicy(recordId, decision.decision(), decision.reason(), ActionStatus.FAILED);
                return persistAndSave(recordId, request.requestId(), scope,
                        new ExecutionOutcome(ActionStatus.FAILED, "Policy denied: " + decision.reason(), Map.of(), null));
            }
            if (decision.decision() == PolicyDecision.REQUIRE_APPROVAL && !approvedResume) {
                if (recordStore != null) recordStore.recordPolicy(recordId, decision.decision(), decision.reason(), ActionStatus.APPROVAL_PENDING);
                if (approvalService == null)
                    return persistAndSave(recordId, request.requestId(), scope,
                            new ExecutionOutcome(ActionStatus.FAILED, "Approval required but approval service is unavailable", Map.of(), null));
                ApprovalStatus latest = approvalService.latestStatus(recordId);
                if (latest == ApprovalStatus.REJECTED || latest == ApprovalStatus.EXPIRED)
                    return persistAndSave(recordId, request.requestId(), scope,
                            new ExecutionOutcome(ActionStatus.FAILED, "Human approval was " + latest.name().toLowerCase(), Map.of(), null));
                var approval = approvalService.pending(recordId);
                if (approval == null) approval = approvalService.create(recordId, request.actor(), Duration.ofHours(24));
                return persistAndSave(recordId, request.requestId(), scope,
                        new ExecutionOutcome(ActionStatus.APPROVAL_PENDING, "Waiting for human approval",
                                Map.of("approvalId", approval.id().toString(), "approvalExpiresAt", approval.expiresAt().toString()), null));
            }
            if (approvedResume && decision.decision() == PolicyDecision.REQUIRE_APPROVAL)
                decision = new PolicyEngine.PolicyResult(PolicyDecision.ALLOW, "Human approval recorded");
    
            if (recordStore != null) recordStore.recordPolicy(recordId, decision.decision(), decision.reason(), ActionStatus.POLICY_CHECKED);
            ActionHandler handler = registry.handler(definition.id());
            if (definition.beforeStateRequired()) {
                try {
                    Object snapshot;
                    if (existingRecord && existingStatus == ActionStatus.CAPTURED && beforeStateStore != null) {
                        snapshot = beforeStateStore.load(recordId.toString());
                    } else {
                        snapshot = handler.captureBeforeState(request);
                        if (snapshot == null) return persistAndSave(recordId, request.requestId(), scope,
                                new ExecutionOutcome(ActionStatus.FAILED, "Required before-state capture returned null; action not executed", Map.of(), null));
                        if (beforeStateStore != null) {
                            String reference = beforeStateStore.save(recordId, snapshot);
                            snapshotReferences.put(request.requestId(), reference);
                            if (recordStore != null) recordStore.recordBeforeStateReference(recordId, reference);
                        }
                    }
                    capturedStates.put(request.requestId(), snapshot);
                } catch (RuntimeException exception) {
                    return persistAndSave(recordId, request.requestId(), scope,
                            new ExecutionOutcome(ActionStatus.FAILED, "Before-state capture/storage failed; action not executed. " + exception.getClass().getSimpleName(), Map.of(), null));
                }
            }
            if (recordStore != null) recordStore.markExecuting(recordId);
            try {
                ExecutionOutcome result = handler.execute(request);
                return persistAndSave(recordId, request.requestId(), scope, result);
            } catch (RuntimeException exception) {
                return persistAndSave(recordId, request.requestId(), scope,
                        new ExecutionOutcome(ActionStatus.UNKNOWN_OUTCOME,
                                "Handler threw; external effect may have occurred. Reconcile before retry. " + exception.getClass().getSimpleName(), Map.of(), null));
            }
        } finally {
            if (executionLease) recordStore.releaseExecution(recordId, executionToken);
        }
    }

    private ExecutionOutcome persistAndSave(UUID recordId, UUID requestId, String scope, ExecutionOutcome outcome) {
        if (recordStore != null) recordStore.recordOutcome(recordId, outcome);
        return save(requestId, scope, outcome);
    }

    private ExecutionOutcome save(UUID id, String scope, ExecutionOutcome outcome) {
        ExecutionOutcome existing = outcomes.get(id);
        if (existing != null && existing.status() == ActionStatus.APPROVAL_PENDING && outcome.status() != ActionStatus.APPROVAL_PENDING) {
            outcomes.put(id, outcome);
            idempotencyResults.put(scope, outcome);
            return outcome;
        }
        outcomes.putIfAbsent(id, outcome);
        idempotencyResults.putIfAbsent(scope, outcomes.get(id));
        return outcomes.get(id);
    }

    private String localFingerprint(ActionRequest request) {
        return canonical(Map.of("actionDefinitionId", request.actionDefinitionId(), "actor", request.actor(),
                "target", request.target(), "payload", request.payload()));
    }

    private String canonical(Object value) {
        if (value == null) return "null";
        if (value instanceof Map<?, ?> map) {
            var sorted = new java.util.TreeMap<String, String>();
            map.forEach((key, item) -> sorted.put(String.valueOf(key), canonical(item)));
            return "map:" + sorted;
        }
        if (value instanceof java.util.Collection<?> collection)
            return "list:" + collection.stream().map(this::canonical).toList();
        return value.getClass().getName() + ":" + value;
    }

    public Object capturedState(UUID requestId) {
        Object inMemory = capturedStates.get(requestId);
        if (inMemory != null) return inMemory;
        String reference = snapshotReferences.get(requestId);
        return reference != null && beforeStateStore != null ? beforeStateStore.load(reference) : null;
    }
    public ExecutionOutcome outcome(UUID requestId) { return outcomes.get(requestId); }
    public UUID recordId(UUID requestId) { return recordIds.getOrDefault(requestId, requestId); }
}
