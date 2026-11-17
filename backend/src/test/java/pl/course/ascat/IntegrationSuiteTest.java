package pl.course.ascat;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end verification over MockMvc against the live application: health probe,
 * dev login for {@code mira}, then token-authenticated reads of the catalog and reports.
 * Requires the docker compose PostgreSQL to be running with the schema and dev credentials seeded.
 */
@SpringBootTest
@ActiveProfiles("dev")
@AutoConfigureMockMvc
class IntegrationSuiteTest {

    private static final String DEV_USERNAME = "mira";
    private static final String DEV_PASSWORD = "ascat_dev_pass";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void healthIsPublicAndReportsUp() throws Exception {
        mockMvc.perform(get("/health"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(containsString("\"status\":\"UP\"")))
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void loginWithDevCredentialsReturnsNonEmptyToken() throws Exception {
        mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", DEV_USERNAME, "password", DEV_PASSWORD))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"));
    }

    @Test
    void samplesRequireTokenAndListWithBearer() throws Exception {
        mockMvc.perform(get("/samples"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/samples").header("Authorization", "Bearer " + loginToken()))
                .andExpect(status().isOk());
    }

    @Test
    void popularityReportIsReadableWithToken() throws Exception {
        mockMvc.perform(get("/reports/popularity").header("Authorization", "Bearer " + loginToken()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void tagsReportIsReadableWithToken() throws Exception {
        mockMvc.perform(get("/reports/tags").header("Authorization", "Bearer " + loginToken()))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    private String loginToken() throws Exception {
        String body = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", DEV_USERNAME, "password", DEV_PASSWORD))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        String token = objectMapper.readTree(body).get("token").asText();
        if (token == null || token.isEmpty()) {
            throw new AssertionError("Login response did not contain a token");
        }
        return token;
    }
}
