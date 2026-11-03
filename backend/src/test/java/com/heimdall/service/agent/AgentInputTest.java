package com.heimdall.service.agent;

import com.heimdall.common.ChangeType;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AgentInputTest {

    @Test
    void inputIsImmutableAndDefensivelyCopied() {
        List<AgentContextFile> mutableList = new ArrayList<>();
        mutableList.add(new AgentContextFile("src/Main.java", ChangeType.MODIFIED, "java",
                "10-20", "5-25", "class Main {}", "+ System.out.println();", 50));

        AgentInput input = new AgentInput(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "acme/repo",
                UUID.randomUUID(),
                42,
                "base123",
                "head456",
                "pull_request.opened",
                mutableList,
                Duration.ofSeconds(15),
                1024 * 1024,
                30
        );

        assertThat(input.contextFiles()).hasSize(1);

        // Modifying original list does not mutate AgentInput
        mutableList.add(new AgentContextFile("src/Other.java", ChangeType.ADDED, "java",
                "1-5", "1-5", "class Other {}", "+ class Other {}", 40));
        assertThat(input.contextFiles()).hasSize(1);

        // Direct modification of returned list throws UnsupportedOperationException
        assertThatThrownBy(() -> input.contextFiles().add(new AgentContextFile("x", ChangeType.DELETED, "txt", null, null, null, null, 0)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void validatesRequiredFields() {
        assertThatThrownBy(() -> new AgentInput(
                null,
                UUID.randomUUID(),
                "acme/repo",
                UUID.randomUUID(),
                42,
                "base",
                "head",
                "event",
                List.of(),
                Duration.ofSeconds(10),
                1000,
                10
        )).isInstanceOf(NullPointerException.class);
    }
}
