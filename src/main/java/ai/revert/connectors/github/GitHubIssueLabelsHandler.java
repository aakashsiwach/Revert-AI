package ai.revert.connectors.github;

import ai.revert.core.model.*;
import ai.revert.core.spi.ActionHandler;
import ai.revert.core.spi.RecoveryHandler;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.client.RestClient;\nimport org.springframework.http.client.JdkClientHttpRequestFactory;\nimport java.net.http.HttpClient;\nimport java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Pattern;

/** GitHub issue-label mutation connector with pre-state capture and optimistic conflict checks. */
public class GitHubIssueLabelsHandler implements ActionHandler, RecoveryHandler {
    public static final String ACTION_ID = "github.issue.labels.set";
    private static final Pattern SAFE_SEGMENT = Pattern.compile("[A-Za-z0-9_.-]+");
    private final RestClient client;
    private final String token;
    public GitHubIssueLabelsHandler(String token) {
        this(token, RestClient.builder());
    }

    /** Builder injection enables deterministic connector tests against a mock HTTP server. */
    public GitHubIssueLabelsHandler(String token, RestClient.Builder builder) {
        this.token = token;
        this.client = builder.baseUrl("https://api.github.com")
                .defaultHeader("Accept", "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .defaultHeader("Authorization", "Bearer " + (token == null ? "" : token)).build();
    }
    @Override public String actionDefinitionId() { return ACTION_ID; }
    @Override public Object captureBeforeState(ActionRequest request) { return Map.of("labels", labels(getIssue(request))); }
    @Override public ExecutionOutcome execute(ActionRequest request) {
        requireToken(); List<String> desired = requestedLabels(request);
        JsonNode result = client.put().uri(issuePath(request) + "/labels").body(Map.of("labels", desired)).retrieve().body(JsonNode.class);
        return new ExecutionOutcome(ActionStatus.SUCCEEDED, "GitHub issue labels updated",
                Map.of("labels", result == null ? desired : labels(result)), null);
    }
    @Override public ConflictCheck verifyNoConflict(ActionRequest request, Object capturedState) {
        try {
            List<String> current = labels(getIssue(request)); List<String> expectedAfter = requestedLabels(request);
            if (!new HashSet<>(current).equals(new HashSet<>(expectedAfter)))
                return new ConflictCheck(false, "Issue labels changed after this action; refusing to overwrite newer edits");
            return new ConflictCheck(true, "Current labels match this action's recorded intended result");
        } catch (RuntimeException exception) { return new ConflictCheck(false, "Unable to verify current GitHub issue state"); }
    }
    @Override @SuppressWarnings("unchecked")
    public RecoveryResult recover(ActionRequest request, Object capturedState) {
        requireToken(); List<String> restore;
        if (capturedState instanceof Map<?, ?> state && state.get("labels") instanceof List<?> prior) {
            restore = prior.stream().map(String::valueOf).toList();
        } else if (capturedState instanceof JsonNode node && node.has("labels") && node.get("labels").isArray()) {
            restore = new ArrayList<>(); node.get("labels").forEach(label -> restore.add(label.asText()));
        } else return new RecoveryResult(false, false, "Captured GitHub labels snapshot is malformed");
        JsonNode result = client.put().uri(issuePath(request) + "/labels").body(Map.of("labels", restore)).retrieve().body(JsonNode.class);
        return new RecoveryResult(true, true, "Restored issue labels to captured before-state: " + (result == null ? restore : labels(result)));
    }
    @Override
    public Verification verifyRecoveredState(ActionRequest request, Object capturedState, RecoveryResult result) {
        try {
            List<String> expected = snapshotLabels(capturedState);
            List<String> actual = labels(getIssue(request));
            if (!new HashSet<>(actual).equals(new HashSet<>(expected)))
                return new Verification(false, "GitHub labels differ from captured before-state");
            return new Verification(true, "GitHub labels match captured before-state");
        } catch (RuntimeException exception) { return new Verification(false, "Unable to read issue labels after recovery"); }
    }
    private List<String> snapshotLabels(Object state) {
        if (state instanceof Map<?, ?> map && map.get("labels") instanceof List<?> list) return list.stream().map(String::valueOf).toList();
        if (state instanceof JsonNode node && node.has("labels") && node.get("labels").isArray()) {
            List<String> values = new ArrayList<>(); node.get("labels").forEach(label -> values.add(label.asText())); return values;
        }
        throw new IllegalArgumentException("Captured GitHub labels snapshot is malformed");
    }
    private JsonNode getIssue(ActionRequest request) { requireToken(); return client.get().uri(issuePath(request)).retrieve().body(JsonNode.class); }
    private String issuePath(ActionRequest request) {
        String owner = string(request.payload(), "owner"), repo = string(request.payload(), "repo");
        Object number = request.payload().get("issueNumber");
        if (!(number instanceof Number n) || n.longValue() <= 0) throw new IllegalArgumentException("issueNumber must be a positive number");
        if (!SAFE_SEGMENT.matcher(owner).matches() || !SAFE_SEGMENT.matcher(repo).matches()) throw new IllegalArgumentException("Invalid GitHub owner or repository name");
        return "/repos/" + owner + "/" + repo + "/issues/" + n.longValue();
    }
    private List<String> requestedLabels(ActionRequest request) {
        Object value = request.payload().get("labels");
        if (!(value instanceof List<?> list)) throw new IllegalArgumentException("labels must be a string array");
        List<String> result = new ArrayList<>();
        for (Object label : list) { if (!(label instanceof String s) || s.isBlank()) throw new IllegalArgumentException("Each label must be a non-empty string"); result.add(s); }
        return List.copyOf(result);
    }
    private List<String> labels(JsonNode issueOrLabels) {
        JsonNode source = issueOrLabels.has("labels") ? issueOrLabels.get("labels") : issueOrLabels;
        List<String> result = new ArrayList<>();
        if (source != null && source.isArray()) for (JsonNode label : source) {
            if (label.isTextual()) result.add(label.asText()); else if (label.hasNonNull("name")) result.add(label.get("name").asText());
        }
        return List.copyOf(result);
    }
    private String string(Map<String, Object> payload, String key) {
        Object value = payload.get(key); if (!(value instanceof String s) || s.isBlank()) throw new IllegalArgumentException(key + " is required"); return s;
    }
    private void requireToken() { if (token == null || token.isBlank()) throw new IllegalStateException("Set REVERT_AI_GITHUB_TOKEN to enable GitHub connector calls"); }
}