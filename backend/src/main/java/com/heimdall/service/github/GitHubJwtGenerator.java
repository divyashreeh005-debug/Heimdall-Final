package com.heimdall.service.github;

import com.heimdall.config.HeimdallProperties;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class GitHubJwtGenerator {

    private static final Logger log = LoggerFactory.getLogger(GitHubJwtGenerator.class);
    private static final String HEADER_JSON = "{\"alg\":\"RS256\",\"typ\":\"JWT\"}";

    private final HeimdallProperties properties;

    public GitHubJwtGenerator(HeimdallProperties properties) {
        this.properties = properties;
    }

    public String createJwt() {
        HeimdallProperties.GitHub githubConfig = properties.getGithub();
        String appId = githubConfig.getAppId();
        if (appId == null || appId.isBlank()) {
            throw new IllegalStateException("GitHub App ID is not configured");
        }

        PrivateKey privateKey = loadPrivateKey();
        long nowSeconds = Instant.now().getEpochSecond();
        long issuedAt = nowSeconds - 60; // Clock drift allowance
        long expiresAt = nowSeconds + (9 * 60); // 9 minutes valid

        String payloadJson = "{\"iss\":\"" + appId + "\",\"iat\":" + issuedAt + ",\"exp\":" + expiresAt + "}";

        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String encodedHeader = encoder.encodeToString(HEADER_JSON.getBytes(StandardCharsets.UTF_8));
        String encodedPayload = encoder.encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        String signingInput = encodedHeader + "." + encodedPayload;

        try {
            Signature signature = Signature.getInstance("SHA256withRSA");
            signature.initSign(privateKey);
            signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
            byte[] signatureBytes = signature.sign();
            String encodedSignature = encoder.encodeToString(signatureBytes);
            return signingInput + "." + encodedSignature;
        } catch (Exception ex) {
            log.error("Failed to sign GitHub App JWT: {}", ex.getMessage());
            throw new RuntimeException("Could not sign GitHub App JWT", ex);
        }
    }

    public PrivateKey loadPrivateKey() {
        HeimdallProperties.GitHub githubConfig = properties.getGithub();
        String keyPath = githubConfig.getPrivateKeyPath();
        String rawKey = githubConfig.getPrivateKey();

        String pemContent = null;

        if (keyPath != null && !keyPath.isBlank()) {
            try {
                pemContent = Files.readString(Path.of(keyPath), StandardCharsets.UTF_8);
            } catch (Exception ex) {
                throw new IllegalStateException("Failed to read private key from path: " + keyPath, ex);
            }
        } else if (rawKey != null && !rawKey.isBlank()) {
            pemContent = rawKey.replace("\\n", "\n");
        }

        if (pemContent == null || pemContent.isBlank()) {
            throw new IllegalStateException("GitHub App private key is not configured");
        }

        // --- AGGRESSIVE CLEANING START ---
        // Remove quotes if PowerShell added them
        pemContent = pemContent.trim();
        if (pemContent.startsWith("\"") && pemContent.endsWith("\"")) {
            pemContent = pemContent.substring(1, pemContent.length() - 1);
        }

        // Strip all Windows carriage returns (\r) and leading/trailing spaces per line
        pemContent = pemContent.replace("\r", "");
        pemContent = pemContent.lines()
                .map(String::trim)
                .filter(line -> !line.isEmpty())
                .collect(java.util.stream.Collectors.joining("\n"));

        // Ensure it ends with a newline (BouncyCastle requires this)
        if (!pemContent.endsWith("\n")) {
            pemContent += "\n";
        }
        // --- AGGRESSIVE CLEANING END ---

        try (Reader reader = new StringReader(pemContent);
                PEMParser parser = new PEMParser(reader)) {
            Object parsed = parser.readObject();
            JcaPEMKeyConverter converter = new JcaPEMKeyConverter();

            if (parsed instanceof PEMKeyPair pair) {
                return converter.getPrivateKey(pair.getPrivateKeyInfo());
            } else if (parsed instanceof PrivateKeyInfo info) {
                return converter.getPrivateKey(info);
            } else {
                throw new IllegalArgumentException(
                        "Unsupported private key object: " + (parsed != null ? parsed.getClass().getName() : "null"));
            }
        } catch (Exception ex) {
            log.error("Failed to parse RSA private key: {}", ex.getMessage());
            throw new IllegalStateException("Invalid RSA private key", ex);
        }
    }
}
