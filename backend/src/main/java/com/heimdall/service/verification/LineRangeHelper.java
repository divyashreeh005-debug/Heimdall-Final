package com.heimdall.service.verification;

import java.util.ArrayList;
import java.util.List;

public final class LineRangeHelper {

    private LineRangeHelper() {}

    public record Range(int start, int end) {
        public boolean contains(int line) {
            return line >= start && line <= end;
        }

        public boolean overlaps(int otherStart, int otherEnd) {
            return Math.max(start, otherStart) <= Math.min(end, otherEnd);
        }
    }

    public static List<Range> parseRanges(String rangeStr) {
        if (rangeStr == null || rangeStr.isBlank()) {
            return List.of();
        }
        List<Range> list = new ArrayList<>();
        String[] parts = rangeStr.split(",");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) continue;
            try {
                if (trimmed.contains("-")) {
                    String[] bounds = trimmed.split("-");
                    int s = Integer.parseInt(bounds[0].trim());
                    int e = Integer.parseInt(bounds[1].trim());
                    if (s <= e && s > 0) {
                        list.add(new Range(s, e));
                    }
                } else {
                    int p = Integer.parseInt(trimmed);
                    if (p > 0) {
                        list.add(new Range(p, p));
                    }
                }
            } catch (NumberFormatException ignored) {}
        }
        return list;
    }

    public static boolean overlapsAny(List<Range> ranges, int startLine, int endLine) {
        if (ranges.isEmpty()) {
            return false;
        }
        for (Range r : ranges) {
            if (r.overlaps(startLine, endLine)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isWithinAny(List<Range> ranges, int startLine, int endLine) {
        if (ranges.isEmpty()) {
            return true; // No explicit boundary constraint defined
        }
        for (Range r : ranges) {
            if (startLine >= r.start() && endLine <= r.end()) {
                return true;
            }
        }
        return false;
    }
}
