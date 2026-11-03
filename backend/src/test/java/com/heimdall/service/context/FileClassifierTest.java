package com.heimdall.service.context;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FileClassifierTest {

    private FileClassifier classifier;

    @BeforeEach
    void setUp() {
        classifier = new FileClassifier();
    }

    @Test
    void detectsBinaryFilesCorrectly() {
        assertThat(classifier.isBinary("image.png")).isTrue();
        assertThat(classifier.isBinary("docs/diagram.jpeg")).isTrue();
        assertThat(classifier.isBinary("lib/native.dll")).isTrue();
        assertThat(classifier.isBinary("build/classes/App.class")).isTrue();
        assertThat(classifier.isBinary("archive.zip")).isTrue();

        assertThat(classifier.isBinary("src/App.java")).isFalse();
        assertThat(classifier.isBinary("frontend/App.tsx")).isFalse();
        assertThat(classifier.isBinary("README.md")).isFalse();
    }

    @Test
    void detectsSensitiveAndSecretFiles() {
        assertThat(classifier.isSensitive(".env")).isTrue();
        assertThat(classifier.isSensitive("config/.env.production")).isTrue();
        assertThat(classifier.isSensitive(".aws/credentials")).isTrue();
        assertThat(classifier.isSensitive(".ssh/id_rsa")).isTrue();
        assertThat(classifier.isSensitive("certs/server.key")).isTrue();
        assertThat(classifier.isSensitive("security/private.pem")).isTrue();
        assertThat(classifier.isSensitive("auth/service-account.json")).isTrue();

        assertThat(classifier.isSensitive("src/main/java/SecurityConfig.java")).isFalse();
        assertThat(classifier.isSensitive("package.json")).isFalse();
        assertThat(classifier.isSensitive("docker-compose.yml")).isFalse();
    }

    @Test
    void detectsLanguagesFromExtension() {
        assertThat(classifier.detectLanguage("OrderService.java")).isEqualTo("Java");
        assertThat(classifier.detectLanguage("component.tsx")).isEqualTo("TypeScript");
        assertThat(classifier.detectLanguage("main.go")).isEqualTo("Go");
        assertThat(classifier.detectLanguage("script.py")).isEqualTo("Python");
        assertThat(classifier.detectLanguage("schema.sql")).isEqualTo("SQL");
        assertThat(classifier.detectLanguage("Dockerfile")).isEqualTo("Dockerfile");
        assertThat(classifier.detectLanguage("unknown.xyz123")).isEqualTo("text");
    }
}
