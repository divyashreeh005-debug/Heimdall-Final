package com.heimdall.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.api.dto.AuthDtos;
import com.heimdall.persistence.entity.UserEntity;
import com.heimdall.persistence.repository.UserRepository;
import com.heimdall.security.HeimdallAuthenticationToken;
import com.heimdall.security.HeimdallUserPrincipal;
import jakarta.servlet.http.Cookie;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    private Cookie csrfCookie;

    @BeforeEach
    void setUp() {
        userRepository.deleteAll();
        csrfCookie = null;
    }

    @Test
    void registerAndLoginFlow() throws Exception {
        AuthDtos.RegisterRequest regRequest = new AuthDtos.RegisterRequest(
                "engineer@company.com",
                "SecurePassword123!",
                "Lead Engineer"
        );

        String csrf = csrfToken();
        MvcResult regResult = mockMvc.perform(post("/api/v1/auth/register")
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", csrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.email").value("engineer@company.com"))
                .andExpect(jsonPath("$.fullName").value("Lead Engineer"))
                .andReturn();

        AuthDtos.AuthResponse regResponse = objectMapper.readValue(
                regResult.getResponse().getContentAsString(),
                AuthDtos.AuthResponse.class
        );
        assertThat(regResponse.userId()).isNotBlank();

        AuthDtos.LoginRequest loginReq = new AuthDtos.LoginRequest(
                "engineer@company.com",
                "SecurePassword123!"
        );

        String loginCsrf = csrfToken();
        mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(csrfCookie)
                        .header("X-XSRF-TOKEN", loginCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.email").value("engineer@company.com"))
                .andReturn();

        // Build the principal from the persisted user
        UserEntity user = userRepository.findByEmail("engineer@company.com").orElseThrow();
        HeimdallUserPrincipal principal = new HeimdallUserPrincipal(
                user.getId(),
                user.getEmail(),
                Set.of(),
                false
        );
        HeimdallAuthenticationToken authToken = new HeimdallAuthenticationToken(principal);

                // Fetch /me using the SecurityMockMvcRequestPostProcessors.authentication()
        // This injects the custom HeimdallAuthenticationToken directly into the
        // SecurityContext for the request, bypassing the need for MockHttpSession.
        mockMvc.perform(get("/api/v1/auth/me")
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(authToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("engineer@company.com"))
                .andExpect(jsonPath("$.fullName").value("Lead Engineer"));
        // Login with bad password fails with 401.
        AuthDtos.LoginRequest badReq = new AuthDtos.LoginRequest(
                "engineer@company.com",
                "WrongPassword!"
        );
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-XSRF-TOKEN", csrfToken())
                        .cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void duplicateRegistrationIsRejected() throws Exception {
        AuthDtos.RegisterRequest regRequest = new AuthDtos.RegisterRequest(
                "alice@example.com",
                "Password123!",
                "Alice"
        );

        mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-XSRF-TOKEN", csrfToken())
                        .cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-XSRF-TOKEN", csrfToken())
                        .cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isConflict());
    }

    private String csrfToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andReturn();
        csrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        return result.getResponse().getContentAsString();
    }
}