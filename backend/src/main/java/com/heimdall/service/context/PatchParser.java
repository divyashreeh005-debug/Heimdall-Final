package com.heimdall.service.context;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class PatchParser {

    public record LineRange(int start, int end) {
        @Override
        public String toString() {
            return start == end ? String.valueOf(start) : start + "-" + end;
        }
    }

    public record ParsedPatch(
            List<LineRange> changedRanges,
            int totalAddedLines,
            int totalDeletedLines
    ) {}

    // Example hunk header: @@ -10,4 +10,6 @@
    private static final Pattern HUNK_HEADER_PATTERN = Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@");

    public ParsedPatch parsePatch(String patch) {
        if (patch == null || patch.isBlank()) {
            return new ParsedPatch(List.of(), 0, 0);
        }

        List<LineRange> ranges = new ArrayList<>();
        int added = 0;
        int deleted = 0;

        String[] lines = patch.split("\r?\n");
        int currentHeadLine = 0;
        int hunkStart = 0;
        int hunkEnd = 0;
        boolean inHunk = false;

        for (String line : lines) {
            Matcher matcher = HUNK_HEADER_PATTERN.matcher(line);
            if (matcher.find()) {
                if (inHunk && hunkStart > 0) {
                    ranges.add(new LineRange(hunkStart, Math.max(hunkStart, hunkEnd)));
                }
                currentHeadLine = Integer.parseInt(matcher.group(3));
                hunkStart = 0;
                hunkEnd = 0;
                inHunk = true;
                continue;
            }

            if (!inHunk) {
                continue;
            }

            if (line.startsWith("+") && !line.startsWith("+++")) {
                added++;
                if (hunkStart == 0) {
                    hunkStart = currentHeadLine;
                }
                hunkEnd = currentHeadLine;
                currentHeadLine++;
            } else if (line.startsWith("-") && !line.startsWith("---")) {
                deleted++;
                // Deletion point in head code
                if (hunkStart == 0) {
                    hunkStart = currentHeadLine;
                }
                hunkEnd = Math.max(hunkEnd, currentHeadLine);
            } else {
                // Context line (' ' or no prefix)
                if (hunkStart > 0) {
                    ranges.add(new LineRange(hunkStart, Math.max(hunkStart, hunkEnd)));
                    hunkStart = 0;
                    hunkEnd = 0;
                }
                currentHeadLine++;
            }
        }

        if (hunkStart > 0) {
            ranges.add(new LineRange(hunkStart, Math.max(hunkStart, hunkEnd)));
        }

        return new ParsedPatch(ranges, added, deleted);
    }

    public String extractSurroundingContext(String fullFileContent, List<LineRange> changedRanges, int surroundingLines) {
        if (fullFileContent == null || fullFileContent.isBlank()) {
            return "";
        }
        if (changedRanges == null || changedRanges.isEmpty()) {
            return fullFileContent;
        }

        String[] allLines = fullFileContent.split("\r?\n");
        int total = allLines.length;

        // Merge overlapping context line windows
        boolean[] includeMask = new boolean[total];
        for (LineRange range : changedRanges) {
            int startIdx = Math.max(0, range.start() - 1 - surroundingLines);
            int endIdx = Math.min(total - 1, range.end() - 1 + surroundingLines);
            for (int i = startIdx; i <= endIdx; i++) {
                includeMask[i] = true;
            }
        }

        StringBuilder sb = new StringBuilder();
        boolean inGap = false;
        for (int i = 0; i < total; i++) {
            if (includeMask[i]) {
                if (inGap) {
                    sb.append("... [lines skipped] ...\n");
                    inGap = false;
                }
                sb.append(String.format("%4d | %s\n", i + 1, allLines[i]));
            } else {
                inGap = true;
            }
        }

        return sb.toString();
    }
}
