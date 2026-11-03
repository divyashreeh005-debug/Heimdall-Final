package com.heimdall.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.api.dto.AuthDtos;
import com.heimdall.persistence.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import jakarta.servlet.http.Cookie;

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
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", csrf)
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

        // Login with correct credentials
        AuthDtos.LoginRequest loginReq = new AuthDtos.LoginRequest(
                "engineer@company.com",
                "SecurePassword123!"
        );

        String loginCsrf = csrfToken();
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .cookie(csrfCookie).header("X-XSRF-TOKEN", loginCsrf)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.email").value("engineer@company.com"))
                .andReturn();

        AuthDtos.AuthResponse loginResponse = objectMapper.readValue(
                loginResult.getResponse().getContentAsString(),
                AuthDtos.AuthResponse.class
        );

        // Fetch /me using the authenticated HTTP session cookie.
        mockMvc.perform(get("/api/v1/auth/me")
                        .session((org.springframework.mock.web.MockHttpSession) loginResult.getRequest().getSession(false)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("engineer@company.com"))
                .andExpect(jsonPath("$.fullName").value("Lead Engineer"));

        // Login with bad password fails with 401
        AuthDtos.LoginRequest badReq = new AuthDtos.LoginRequest(
                "engineer@company.com",
                "WrongPassword!"
        );
        mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-XSRF-TOKEN", csrfToken()).cookie(csrfCookie)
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
                        .header("X-XSRF-TOKEN", csrfToken()).cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/auth/register")
                        .header("X-XSRF-TOKEN", csrfToken()).cookie(csrfCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(regRequest)))
                .andExpect(status().isConflict());
    }
    private String csrfToken() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk()).andReturn();
        csrfCookie = result.getResponse().getCookie("XSRF-TOKEN");
        return result.getResponse().getContentAsString();
    }

}
