package ai.revert.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "REVERT_AI_API_USERNAME=api-user",
        "REVERT_AI_API_PASSWORD=long-api-password-012345",
        "REVERT_AI_APPROVER_USERNAME=reviewer",
        "REVERT_AI_APPROVER_PASSWORD=long-approver-password-012345"
})
@AutoConfigureMockMvc
class ApiRoleSecurityIntegrationTest {
    @Autowired MockMvc mvc;

    private String basic(String username, String password) {
        return "Basic " + java.util.Base64.getEncoder().encodeToString(
                (username + ":" + password).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void actionCatalogIsAvailableOnlyToRequesterRole() throws Exception {
        mvc.perform(get("/api/v1/actions").header("Authorization", basic("api-user", "long-api-password-012345")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/actions").header("Authorization", basic("reviewer", "long-approver-password-012345")))
                .andExpect(status().isForbidden());
    }
}