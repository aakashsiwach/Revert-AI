package ai.revert.connectors.github;

import ai.revert.core.model.ActionRequest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GitHubIssueLabelsHandlerTest {
    @Test
    void capturesUpdatesConflictChecksRestoresAndVerifiesViaGitHubApi() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String issue = "https://api.github.com/repos/acme/demo/issues/123";
        String labels = issue + "/labels";
        server.expect(requestTo(issue)).andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("{\"labels\":[{\"name\":\"old\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(labels)).andExpect(method(org.springframework.http.HttpMethod.PUT))
                .andExpect(content().json("{\"labels\":[\"new\"]}"))
                .andRespond(withSuccess("[{\"name\":\"new\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo(issue)).andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("{\"labels\":[{\"name\":\"new\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(labels)).andExpect(method(org.springframework.http.HttpMethod.PUT))
                .andExpect(content().json("{\"labels\":[\"old\"]}"))
                .andRespond(withSuccess("[{\"name\":\"old\"}]", MediaType.APPLICATION_JSON));
        server.expect(requestTo(issue)).andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("{\"labels\":[{\"name\":\"old\"}]}", MediaType.APPLICATION_JSON));

        var request = new ActionRequest(UUID.randomUUID(), GitHubIssueLabelsHandler.ACTION_ID, "tester",
                "acme/demo#123", "github-labels-test", Map.of("owner", "acme", "repo", "demo",
                "issueNumber", 123, "labels", List.of("new")));
        var handler = new GitHubIssueLabelsHandler("test-token", builder);

        Object snapshot = handler.captureBeforeState(request);
        var execution = handler.execute(request);
        var conflict = handler.verifyNoConflict(request, snapshot);
        var recovery = handler.recover(request, snapshot);
        var verification = handler.verifyRecoveredState(request, snapshot, recovery);

        assertEquals("old", ((List<?>) ((Map<?, ?>) snapshot).get("labels")).get(0));
        assertEquals("SUCCEEDED", execution.status().name());
        assertTrue(conflict.safeToRecover());
        assertTrue(recovery.completed());
        assertTrue(recovery.exactRestore());
        assertTrue(verification.verified());
        server.verify();
    }
    @Test
    void conflictCheckBlocksNewerExternalLabelEdits() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.github.com/repos/acme/demo/issues/123"))
                .andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("{\"labels\":[{\"name\":\"new\"},{\"name\":\"human-added\"}]}", MediaType.APPLICATION_JSON));
        var request = new ActionRequest(UUID.randomUUID(), GitHubIssueLabelsHandler.ACTION_ID, "tester",
                "acme/demo#123", "github-labels-conflict", Map.of("owner", "acme", "repo", "demo",
                "issueNumber", 123, "labels", List.of("new")));
        var handler = new GitHubIssueLabelsHandler("test-token", builder);

        var conflict = handler.verifyNoConflict(request, Map.of("labels", List.of("old")));

        assertFalse(conflict.safeToRecover());
        assertTrue(conflict.message().contains("newer edits"));
        server.verify();
    }

    @Test
    void providerErrorDuringMutationIsPropagatedForUnknownOutcomeHandling() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        String issue = "https://api.github.com/repos/acme/demo/issues/123";
        String labels = issue + "/labels";
        server.expect(requestTo(issue)).andExpect(method(org.springframework.http.HttpMethod.GET))
                .andRespond(withSuccess("{\"labels\":[{\"name\":\"old\"}]}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(labels)).andExpect(method(org.springframework.http.HttpMethod.PUT))
                .andRespond(withStatus(org.springframework.http.HttpStatus.GATEWAY_TIMEOUT)
                        .contentType(MediaType.APPLICATION_JSON).body("{\"message\":\"upstream timeout\"}"));
        var request = new ActionRequest(UUID.randomUUID(), GitHubIssueLabelsHandler.ACTION_ID, "tester",
                "acme/demo#123", "github-labels-timeout", Map.of("owner", "acme", "repo", "demo",
                "issueNumber", 123, "labels", List.of("new")));
        var handler = new GitHubIssueLabelsHandler("test-token", builder);

        handler.captureBeforeState(request);
        assertThrows(org.springframework.web.client.RestClientResponseException.class, () -> handler.execute(request));
        server.verify();
    }

}
