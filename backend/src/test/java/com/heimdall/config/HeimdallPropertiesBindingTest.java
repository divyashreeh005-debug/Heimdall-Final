package com.heimdall.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.util.TestPropertyValues;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verify property‑binding for {@link HeimdallProperties.GitHub}.
 * The test uses both canonical kebab‑case property names and the relaxed
 * environment‑variable style names.
 */
class HeimdallPropertiesBindingTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TestConfig.class);

    @EnableConfigurationProperties(HeimdallProperties.class)
    static class TestConfig {}

    // ----- canonical dotted properties (kebab‑case) -----
    @Test
    void canonicalPropertiesBind() {
        contextRunner.withPropertyValues(
                "heimdall.github.client-id=cid",
                "heimdall.github.client-secret=csecret",
                "heimdall.github.app-slug=aslug",
                "heimdall.github.setup-callback-url=http://localhost/cb"
        ).run(ctx -> {
            HeimdallProperties props = ctx.getBean(HeimdallProperties.class);
            assertThat(props.getGithub().getClientId()).isEqualTo("cid");
            assertThat(props.getGithub().getClientSecret()).isEqualTo("csecret");
            assertThat(props.getGithub().getAppSlug()).isEqualTo("aslug");
            assertThat(props.getGithub().getSetupCallbackUrl()).isEqualTo("http://localhost/cb");
        });
    }

    // ----- relaxed environment‑variable style names -----
    @Test
    void envVariableNamesBind() {
        contextRunner.withPropertyValues(
                "HEIMDALL_GITHUB_CLIENT_ID=cid2",
                "HEIMDALL_GITHUB_CLIENT_SECRET=csecret2",
                "HEIMDALL_GITHUB_APP_SLUG=aslug2",
                "HEIMDALL_GITHUB_SETUP_CALLBACK_URL=http://localhost/cb2"
        ).run(ctx -> {
            HeimdallProperties props = ctx.getBean(HeimdallProperties.class);
            assertThat(props.getGithub().getClientId()).isEqualTo("cid2");
            assertThat(props.getGithub().getClientSecret()).isEqualTo("csecret2");
            assertThat(props.getGithub().getAppSlug()).isEqualTo("aslug2");
            assertThat(props.getGithub().getSetupCallbackUrl()).isEqualTo("http://localhost/cb2");
        });
    }
}
