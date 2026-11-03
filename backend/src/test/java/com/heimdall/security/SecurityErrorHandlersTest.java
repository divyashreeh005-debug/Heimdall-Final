package com.heimdall.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.heimdall.config.HeimdallProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.csrf.DefaultCsrfToken;
import org.springframework.security.web.csrf.InvalidCsrfTokenException;

class SecurityErrorHandlersTest {

    private final ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());

    private SecurityErrorHandlers handlers() {
        HeimdallProperties properties = new HeimdallProperties();
        properties.setFrontendUrl("http://localhost:5173/");
        return new SecurityErrorHandlers(mapper, properties);
    }

    @Test
    void unauthenticatedApiCallUsesTheJsonErrorContract() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/jobs");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers().authenticationEntryPoint().commence(request, response, new InsufficientAuthenticationException("x"));

        assertThat(response.getStatus()).isEqualTo(401);
        JsonNode body = mapper.readTree(response.getContentAsString());
        assertThat(body.get("error").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(body.get("message").asText()).isNotBlank();
        assertThat(body.get("path").asText()).isEqualTo("/api/v1/jobs");
    }

    @Test
    void gitHubBrowserCallbackWithoutSessionRedirectsToSignIn() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", SecurityErrorHandlers.GITHUB_CALLBACK_PATH);
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers().authenticationEntryPoint().commence(request, response, new InsufficientAuthenticationException("x"));

        assertThat(response.getRedirectedUrl()).startsWith("http://localhost:5173/login?reason=session_expired");
    }

    @Test
    void csrfFailureHasItsOwnErrorCodeSoTheClientCanRetry() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/jobs/trigger");
        MockHttpServletResponse response = new MockHttpServletResponse();

        handlers().accessDeniedHandler().handle(request, response,
                new InvalidCsrfTokenException(new DefaultCsrfToken("X-XSRF-TOKEN", "_csrf", "expected"), "actual"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(mapper.readTree(response.getContentAsString()).get("error").asText()).isEqualTo("CSRF_INVALID");
    }
}
