package com.heimdall.service.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PatchParserTest {

    private PatchParser parser;

    @BeforeEach
    void setUp() {
        parser = new PatchParser();
    }

    @Test
    void parsesHunksIntoLineRanges() {
        String patch = """
                @@ -10,6 +10,8 @@ package com.example;
                 import java.util.List;
                 
                +import java.util.Map;
                +import java.util.HashMap;
                 public class Sample {
                @@ -30,4 +32,5 @@ public class Sample {
                     int a = 1;
                -    int b = 2;
                +    int b = 3;
                +    int c = 4;
                 }
                """;

        PatchParser.ParsedPatch result = parser.parsePatch(patch);

        assertThat(result.totalAddedLines()).isEqualTo(4);
        assertThat(result.totalDeletedLines()).isEqualTo(1);
        assertThat(result.changedRanges()).hasSize(2);
        assertThat(result.changedRanges().get(0)).isEqualTo(new PatchParser.LineRange(12, 13));
        assertThat(result.changedRanges().get(1)).isEqualTo(new PatchParser.LineRange(33, 34));
    }

    @Test
    void extractsSurroundingContextWithLineNumbers() {
        StringBuilder fileBuilder = new StringBuilder();
        for (int i = 1; i <= 50; i++) {
            fileBuilder.append("line content ").append(i).append("\n");
        }
        String fullSource = fileBuilder.toString();

        List<PatchParser.LineRange> ranges = List.of(new PatchParser.LineRange(25, 26));

        String snippet = parser.extractSurroundingContext(fullSource, ranges, 2);

        assertThat(snippet).contains("  23 | line content 23");
        assertThat(snippet).contains("  25 | line content 25");
        assertThat(snippet).contains("  26 | line content 26");
        assertThat(snippet).contains("  28 | line content 28");
        assertThat(snippet).doesNotContain("  10 | line content 10");
        assertThat(snippet).doesNotContain("  40 | line content 40");
    }

    @Test
    void handlesEmptyOrNullPatchGracefully() {
        assertThat(parser.parsePatch(null).changedRanges()).isEmpty();
        assertThat(parser.parsePatch("").changedRanges()).isEmpty();
    }
}
