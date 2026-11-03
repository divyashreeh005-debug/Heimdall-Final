package com.heimdall.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class LoginAttemptServiceTest {

    @Test
    void blocksAfterMaxFailuresAndClearsOnSuccess() {
        LoginAttemptService service = new LoginAttemptService();
        String key = LoginAttemptService.key("203.0.113.9", "User@Example.com");

        for (int i = 0; i < LoginAttemptService.MAX_FAILURES; i++) {
            service.checkAllowed(key);
            service.recordFailure(key);
        }

        assertThatThrownBy(() -> service.checkAllowed(key))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(429));

        service.recordSuccess(key);
        assertThatCode(() -> service.checkAllowed(key)).doesNotThrowAnyException();
    }

    @Test
    void keyIgnoresEmailCaseButSeparatesClientAddresses() {
        assertThat(LoginAttemptService.key("203.0.113.9", " USER@example.com "))
                .isEqualTo(LoginAttemptService.key("203.0.113.9", "user@example.com"));
        assertThat(LoginAttemptService.key("203.0.113.9", "user@example.com"))
                .isNotEqualTo(LoginAttemptService.key("198.51.100.4", "user@example.com"));
    }

    @Test
    void failuresForOneAccountDoNotBlockAnother() {
        LoginAttemptService service = new LoginAttemptService();
        String blocked = LoginAttemptService.key("203.0.113.9", "a@example.com");
        String other = LoginAttemptService.key("203.0.113.9", "b@example.com");
        for (int i = 0; i < LoginAttemptService.MAX_FAILURES; i++) {
            service.recordFailure(blocked);
        }
        assertThatCode(() -> service.checkAllowed(other)).doesNotThrowAnyException();
    }
}
