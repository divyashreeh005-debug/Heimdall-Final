package com.heimdall.service.github;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class WebhookSignatureVerifier {

    private static final Logger log = LoggerFactory.getLogger(WebhookSignatureVerifier.class);
    private static final String HMAC_SHA256 = "HmacSHA256";
    private static final String SIGNATURE_PREFIX = "sha256=";

    public boolean verifySignature(byte[] payload, String signatureHeader, String secret) {
        if (signatureHeader == null || signatureHeader.isBlank()) {
            log.warn("Webhook verification failed: missing X-Hub-Signature-256 header");
            return false;
        }

        if (secret == null || secret.isBlank()) {
            log.error("Webhook verification failed: webhook secret is not configured");
            return false;
        }

        if (!signatureHeader.startsWith(SIGNATURE_PREFIX)) {
            log.warn("Webhook verification failed: signature header does not start with '{}'", SIGNATURE_PREFIX);
            return false;
        }

        String providedHex = signatureHeader.substring(SIGNATURE_PREFIX.length()).trim();

        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            SecretKeySpec secretKey = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_SHA256);
            mac.init(secretKey);
            byte[] computedHash = mac.doFinal(payload);

            byte[] providedBytes = hexStringToByteArray(providedHex);
            if (providedBytes == null) {
                log.warn("Webhook verification failed: invalid hex characters in signature header");
                return false;
            }

            boolean matches = MessageDigest.isEqual(computedHash, providedBytes);
            if (!matches) {
                log.warn("Webhook verification failed: signature mismatch");
            }
            return matches;
        } catch (Exception ex) {
            log.error("Unexpected error during webhook signature verification: {}", ex.getMessage());
            return false;
        }
    }

    private byte[] hexStringToByteArray(String s) {
        int len = s.length();
        if (len % 2 != 0) {
            return null;
        }
        byte[] data = new byte[len / 2];
        for (int i = 0; i < len; i += 2) {
            int firstDigit = Character.digit(s.charAt(i), 16);
            int secondDigit = Character.digit(s.charAt(i + 1), 16);
            if (firstDigit == -1 || secondDigit == -1) {
                return null;
            }
            data[i / 2] = (byte) ((firstDigit << 4) + secondDigit);
        }
        return data;
    }
}
