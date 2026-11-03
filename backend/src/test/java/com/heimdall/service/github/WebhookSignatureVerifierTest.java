package com.heimdall.service.github;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WebhookSignatureVerifierTest {

    private WebhookSignatureVerifier verifier;
    private static final String SECRET = "test-webhook-secret-12345";

    @BeforeEach
    void setUp() {
        verifier = new WebhookSignatureVerifier();
    }

    @Test
    void verifiesValidSignature() throws Exception {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        String signature = computeSignature(payload, SECRET);

        boolean valid = verifier.verifySignature(payload, signature, SECRET);

        assertThat(valid).isTrue();
    }

    @Test
    void rejectsTamperedPayload() throws Exception {
        byte[] originalPayload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);
        byte[] tamperedPayload = "{\"action\":\"opened\",\"hacked\":true}".getBytes(StandardCharsets.UTF_8);
        String signature = computeSignature(originalPayload, SECRET);

        boolean valid = verifier.verifySignature(tamperedPayload, signature, SECRET);

        assertThat(valid).isFalse();
    }

    @Test
    void rejectsInvalidSignatureHex() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        boolean valid = verifier.verifySignature(payload, "sha256=invalidhexstring12345", SECRET);

        assertThat(valid).isFalse();
    }

    @Test
    void rejectsMissingSignaturePrefix() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        boolean valid = verifier.verifySignature(payload, "abcdef123456", SECRET);

        assertThat(valid).isFalse();
    }

    @Test
    void rejectsNullOrEmptySignature() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(verifier.verifySignature(payload, null, SECRET)).isFalse();
        assertThat(verifier.verifySignature(payload, "", SECRET)).isFalse();
        assertThat(verifier.verifySignature(payload, "   ", SECRET)).isFalse();
    }

    @Test
    void rejectsWhenSecretIsMissing() {
        byte[] payload = "{\"action\":\"opened\"}".getBytes(StandardCharsets.UTF_8);

        assertThat(verifier.verifySignature(payload, "sha256=123456", null)).isFalse();
        assertThat(verifier.verifySignature(payload, "sha256=123456", "")).isFalse();
    }

    private static String computeSignature(byte[] payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] hash = mac.doFinal(payload);
        StringBuilder sb = new StringBuilder("sha256=");
        for (byte b : hash) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }
}
