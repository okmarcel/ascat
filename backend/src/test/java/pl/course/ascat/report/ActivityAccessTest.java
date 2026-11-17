package pl.course.ascat.report;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import pl.course.ascat.AscatProperties;
import pl.course.ascat.config.SecurityConfig;
import pl.course.ascat.security.*;
import pl.course.ascat.user.UserRepository;

@WebMvcTest(ReportsController.class)
@EnableConfigurationProperties(AscatProperties.class)
@Import({SecurityConfig.class, JwtAuthFilter.class})
class ActivityAccessTest {
    @Autowired MockMvc mvc;
    @MockBean ReportRepository reports;
    @MockBean CurrentUser currentUser;
    @MockBean JwtService jwt;
    @MockBean UserRepository users;
    @Test void anonymousIsDenied() throws Exception {
        mvc.perform(get("/reports/activity")).andExpect(status().isUnauthorized());
    }
    @Test @WithMockUser(roles = "USER") void userIsDenied() throws Exception {
        mvc.perform(get("/reports/activity")).andExpect(status().isForbidden());
        verifyNoInteractions(reports);
    }
    @Test @WithMockUser(roles = "ADMIN") void adminCanRead() throws Exception {
        when(currentUser.require()).thenReturn(new AuthPrincipal(1, "admin", "admin"));
        mvc.perform(get("/reports/activity")).andExpect(status().isOk());
        verify(reports).activity();
    }
}
