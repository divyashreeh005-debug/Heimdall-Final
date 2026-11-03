package com.heimdall.service.github;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.heimdall.config.HeimdallProperties;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GitHubJwtGeneratorTest {

    private KeyPair keyPair;
    private String pemPrivateKey;
    private HeimdallProperties properties;
    private GitHubJwtGenerator generator;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        keyPair = kpg.generateKeyPair();

        String base64Key = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(keyPair.getPrivate().getEncoded());
        pemPrivateKey = "-----BEGIN PRIVATE KEY-----\n" + base64Key + "\n-----END PRIVATE KEY-----";

        properties = new HeimdallProperties();
        properties.getGithub().setAppId("123456");
        properties.getGithub().setPrivateKey(pemPrivateKey);

        generator = new GitHubJwtGenerator(properties);
        objectMapper = new ObjectMapper();
    }

    @Test
    void generatesValidSignedJwt() throws Exception {
        String jwt = generator.createJwt();
        assertThat(jwt).isNotNull().contains(".");

        String[] parts = jwt.split("\\.");
        assertThat(parts).hasSize(3);

        Base64.Decoder decoder = Base64.getUrlDecoder();
        String headerJson = new String(decoder.decode(parts[0]), StandardCharsets.UTF_8);
        String payloadJson = new String(decoder.decode(parts[1]), StandardCharsets.UTF_8);
        byte[] signatureBytes = decoder.decode(parts[2]);

        JsonNode header = objectMapper.readTree(headerJson);
        assertThat(header.get("alg").asText()).isEqualTo("RS256");
        assertThat(header.get("typ").asText()).isEqualTo("JWT");

        JsonNode payload = objectMapper.readTree(payloadJson);
        assertThat(payload.get("iss").asText()).isEqualTo("123456");
        assertThat(payload.has("iat")).isTrue();
        assertThat(payload.has("exp")).isTrue();

        // Verify cryptographic signature with the public key
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(keyPair.getPublic());
        verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.UTF_8));
        boolean verified = verifier.verify(signatureBytes);

        assertThat(verified).isTrue();
    }

    @Test
    void failsWhenAppIdMissing() {
        properties.getGithub().setAppId("");

        assertThatThrownBy(() -> generator.createJwt())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("App ID is not configured");
    }

    @Test
    void failsWhenPrivateKeyMissing() {
        properties.getGithub().setPrivateKey("");
        properties.getGithub().setPrivateKeyPath("");

        assertThatThrownBy(() -> generator.createJwt())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("private key is not configured");
    }
}
