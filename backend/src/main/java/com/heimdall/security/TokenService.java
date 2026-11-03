package com.heimdall.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
@Deprecated(forRemoval = false)
public class TokenService {

    private final byte[] secretKeyBytes;
    private final ObjectMapper objectMapper;
    private final long tokenValiditySeconds = 86400 * 7; // 7 days

    public TokenService(
            @Value("${heimdall.security.token-secret:}") String secret,
            ObjectMapper objectMapper) {
        this.secretKeyBytes = secret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = objectMapper;
    }

    public record UserTokenPayload(UUID userId, String email, String role, long exp) {}

    public String generateUserToken(UUID userId, String email, String role) {
        long exp = Instant.now().getEpochSecond() + tokenValiditySeconds;
        UserTokenPayload payload = new UserTokenPayload(userId, email, role, exp);
        try {
            String payloadJson = objectMapper.writeValueAsString(payload);
            String encodedPayload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
            String signature = sign(encodedPayload);
            return encodedPayload + "." + signature;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to generate user token", e);
        }
    }

    public UserTokenPayload parseAndVerifyToken(String token) {
        if (token == null || !token.contains(".")) {
            return null;
        }
        String[] parts = token.split("\\.");
        if (parts.length != 2) {
            return null;
        }
        String encodedPayload = parts[0];
        String expectedSignature = sign(encodedPayload);
        if (!MessageDigest.isEqual(parts[1].getBytes(StandardCharsets.UTF_8), expectedSignature.getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        try {
            byte[] payloadBytes = Base64.getUrlDecoder().decode(encodedPayload);
            UserTokenPayload payload = objectMapper.readValue(payloadBytes, UserTokenPayload.class);
            if (Instant.now().getEpochSecond() > payload.exp()) {
                return null;
            }
            return payload;
        } catch (Exception e) {
            return null;
        }
    }

    private String sign(String data) {
        if (secretKeyBytes.length < 32) {
            throw new IllegalStateException("HEIMDALL_SECURITY_TOKEN_SECRET must contain at least 32 bytes before GitHub installation state can be used");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secretKeyBytes, "HmacSHA256"));
            byte[] rawSig = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(rawSig);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compute HMAC-SHA256 signature", e);
        }
    }
}
