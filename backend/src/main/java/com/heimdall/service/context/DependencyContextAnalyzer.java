package com.heimdall.service.context;

import com.fasterxml.jackson.databind.JsonNode;
import com.heimdall.service.context.PatchParser.LineRange;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Dependency-aware analyzer for repository-wide PR context.
 * Extracts changed symbols and outbound imports from modified PR files,
 * ranks candidate repository files (callees, test companions, same-package callers,
 * and remaining modules), and builds focused line windows for large files.
 */
@Component
public class DependencyContextAnalyzer {

    private static final int MAX_FOCUSED_FULL_LINES = 100;
    private static final int HEADER_LINES_FOR_LARGE_FILES = 15;
    private static final int SURROUNDING_MATCH_LINES = 15;

    private static final Set<String> IGNORED_SEGMENTS = Set.of(
            "node_modules", ".git", "dist", "build", "target", "out",
            "venv", ".venv", "__pycache__", "vendor", ".next", ".nuxt", "coverage"
    );

    private static final Set<String> IGNORED_SYMBOL_NAMES = Set.of(
            "if", "for", "while", "switch", "catch", "return", "throw", "new",
            "main", "init", "setup", "teardown", "get", "set", "run", "call",
            "tostring", "equals", "hashcode", "valueof", "builder", "of", "from",
            "constructor", "render", "test", "describe", "it", "expect"
    );

    private static final Pattern PYTHON_FROM_IMPORT = Pattern.compile("(?m)^\\s*from\\s+([\\w.]+)\\s+import\\b");
    private static final Pattern PYTHON_IMPORT = Pattern.compile("(?m)^\\s*import\\s+([\\w.,\\s]+)");
    private static final Pattern JS_TS_IMPORT = Pattern.compile(
            "(?m)(?:from|require\\s*\\()\\s*['\"]([^'\"\\r\\n]+)['\"]"
    );
    private static final Pattern JAVA_KT_IMPORT = Pattern.compile(
            "(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+)\\s*;?"
    );

    private static final Pattern PYTHON_DECL = Pattern.compile(
            "(?m)^\\s*(?:async\\s+def|def|class)\\s+([a-zA-Z_]\\w*)\\b"
    );
    private static final Pattern JS_TS_DECL = Pattern.compile(
            "(?m)^\\s*(?:export\\s+)?(?:default\\s+)?(?:async\\s+)?(?:function|class|interface|type)\\s+([a-zA-Z_$][\\w$]*)\\b"
                    + "|^\\s*(?:export\\s+)?(?:const|let|var)\\s+([a-zA-Z_$][\\w$]*)\\s*=\\s*(?:async\\s+)?(?:\\([^)]*\\)|[a-zA-Z_$][\\w$]*)\\s*=>"
    );
    private static final Pattern JAVA_C_LIKE_DECL = Pattern.compile(
            "(?m)^\\s*(?:public|private|protected|internal|static|final|abstract|override|suspend|\\s)*"
                    + "(?:(?:class|interface|record|enum|struct)\\s+([a-zA-Z_]\\w*)"
                    + "|[\\w<>\\[\\],.?\\s]+\\s+([a-zA-Z_]\\w*)\\s*\\([^;{}]*\\)\\s*(?:throws\\s+[\\w.,\\s]+)?\\{)"
    );
    private static final Pattern GO_DECL = Pattern.compile(
            "(?m)^\\s*(?:func\\s+(?:\\([^)]+\\)\\s*)?([a-zA-Z_]\\w*)\\s*\\(|type\\s+([a-zA-Z_]\\w*)\\s+(?:struct|interface)\\b)"
    );

    private static final List<String> JS_TS_SUFFIXES = List.of(
            "", ".ts", ".tsx", ".js", ".jsx", "/index.ts", "/index.tsx", "/index.js", "/index.jsx"
    );

    public record RankedCandidate(String path, boolean exactCallee, boolean sameDir, boolean testCompanion) {}

    public record FocusedSource(String content, String retrievedLineRanges, boolean truncated) {}

    public boolean isIgnoredRepoPath(String path) {
        if (path == null || path.isBlank()) {
            return true;
        }
        String normalized = path.replace('\\', '/').toLowerCase(Locale.ROOT);
        for (String segment : normalized.split("/")) {
            if (IGNORED_SEGMENTS.contains(segment)) {
                return true;
            }
        }
        return false;
    }

    public Set<String> extractBaseNames(Set<String> paths) {
        Set<String> baseNames = new LinkedHashSet<>();
        for (String path : paths) {
            String name = extractBaseName(path);
            if (!name.isBlank()) {
                baseNames.add(name);
            }
        }
        return baseNames;
    }

    public static String extractBaseName(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String normalized = path.replace('\\', '/');
        String fileName = normalized.contains("/") ? normalized.substring(normalized.lastIndexOf('/') + 1) : normalized;
        int dotIdx = fileName.lastIndexOf('.');
        return dotIdx > 0 ? fileName.substring(0, dotIdx) : fileName;
    }

    public static String extractParentDir(String path) {
        if (path == null || path.isBlank()) {
            return "";
        }
        String normalized = path.replace('\\', '/');
        int lastSlash = normalized.lastIndexOf('/');
        return lastSlash > 0 ? normalized.substring(0, lastSlash) : "";
    }

    public Set<String> extractChangedSymbols(List<GitHubPullRequestFile> prFiles, Map<String, String> changedFullSources) {
        Set<String> symbols = new LinkedHashSet<>();

        for (GitHubPullRequestFile file : prFiles) {
            if (file.filename() == null) {
                continue;
            }
            if (file.patch() != null && !file.patch().isBlank()) {
                // Extract declarations appearing on changed patch lines (+/- or hunk context headers)
                StringBuilder patchLines = new StringBuilder();
                for (String line : file.patch().split("\r?\n")) {
                    if (line.startsWith("@@")) {
                        int secondAt = line.indexOf("@@", 2);
                        if (secondAt >= 0 && secondAt + 2 < line.length()) {
                            patchLines.append(line.substring(secondAt + 2).trim()).append('\n');
                        }
                    } else if ((line.startsWith("+") || line.startsWith("-"))
                            && !line.startsWith("+++") && !line.startsWith("---")) {
                        patchLines.append(line.substring(1)).append('\n');
                    }
                }
                collectDeclarations(patchLines.toString(), symbols);
            }

            String fullSource = changedFullSources.get(file.filename());
            if (fullSource != null && !fullSource.isBlank()) {
                // For small/medium changed files, also collect primary top-level declarations
                collectDeclarations(fullSource, symbols);
            }
        }

        return symbols;
    }

    private void collectDeclarations(String text, Set<String> out) {
        if (text == null || text.isBlank()) {
            return;
        }
        addGroupMatches(PYTHON_DECL.matcher(text), out, 1);
        addGroupMatches(JS_TS_DECL.matcher(text), out, 1, 2);
        addGroupMatches(JAVA_C_LIKE_DECL.matcher(text), out, 1, 2);
        addGroupMatches(GO_DECL.matcher(text), out, 1, 2);
    }

    private static void addGroupMatches(Matcher matcher, Set<String> out, int... groups) {
        while (matcher.find()) {
            for (int g : groups) {
                if (g <= matcher.groupCount()) {
                    String candidate = matcher.group(g);
                    if (isUsefulSymbol(candidate)) {
                        out.add(candidate);
                    }
                }
            }
        }
    }

    private static boolean isUsefulSymbol(String candidate) {
        if (candidate == null || candidate.length() < 3) {
            return false;
        }
        return !IGNORED_SYMBOL_NAMES.contains(candidate.toLowerCase(Locale.ROOT));
    }

    /**
     * Resolves outbound import references from changed PR files against the repository tree
     * so callee files are identified directly without speculative API fetches.
     */
    public Set<String> resolveExactCalleePaths(
            Map<String, String> changedFullSources,
            List<String> eligibleTreePaths
    ) {
        if (changedFullSources.isEmpty() || eligibleTreePaths.isEmpty()) {
            return Set.of();
        }

        Set<String> treeSet = new HashSet<>(eligibleTreePaths);
        Set<String> exactMatches = new LinkedHashSet<>();

        for (Map.Entry<String, String> entry : changedFullSources.entrySet()) {
            String sourcePath = entry.getKey().replace('\\', '/');
            String content = entry.getValue();
            if (content == null || content.isBlank()) {
                continue;
            }
            String parentDir = extractParentDir(sourcePath);

            // 1. Python imports
            Matcher pyFrom = PYTHON_FROM_IMPORT.matcher(content);
            while (pyFrom.find()) {
                matchPythonModule(pyFrom.group(1), parentDir, eligibleTreePaths, treeSet, exactMatches);
            }
            Matcher pyImp = PYTHON_IMPORT.matcher(content);
            while (pyImp.find()) {
                for (String mod : pyImp.group(1).split(",")) {
                    String clean = mod.trim().split("\\s+")[0];
                    matchPythonModule(clean, parentDir, eligibleTreePaths, treeSet, exactMatches);
                }
            }

            // 2. JS / TS relative & alias imports
            Matcher jsImp = JS_TS_IMPORT.matcher(content);
            while (jsImp.find()) {
                String spec = jsImp.group(1).trim();
                if (spec.startsWith(".")) {
                    String resolvedBase = normalizeRelativePath(parentDir, spec);
                    for (String suffix : JS_TS_SUFFIXES) {
                        String candidate = resolvedBase + suffix;
                        if (treeSet.contains(candidate)) {
                            exactMatches.add(candidate);
                        }
                    }
                } else {
                    String suffixBase = spec.replaceFirst("^@/", "");
                    for (String suffix : JS_TS_SUFFIXES) {
                        matchPathSuffix(suffixBase + suffix, eligibleTreePaths, exactMatches);
                    }
                }
            }

            // 3. Java / Kotlin imports
            Matcher javaImp = JAVA_KT_IMPORT.matcher(content);
            while (javaImp.find()) {
                String fqn = javaImp.group(1).trim();
                if (fqn.startsWith("java.") || fqn.startsWith("javax.") || fqn.startsWith("jakarta.")
                        || fqn.startsWith("org.springframework.") || fqn.startsWith("org.slf4j.")
                        || fqn.startsWith("com.fasterxml.")) {
                    continue;
                }
                String classPath = fqn.replace('.', '/');
                matchPathSuffix(classPath + ".java", eligibleTreePaths, exactMatches);
                matchPathSuffix(classPath + ".kt", eligibleTreePaths, exactMatches);
            }
        }

        // Remove the changed files themselves
        exactMatches.removeAll(changedFullSources.keySet());
        return exactMatches;
    }

    private static void matchPythonModule(
            String moduleSpec,
            String parentDir,
            List<String> eligibleTreePaths,
            Set<String> treeSet,
            Set<String> out
    ) {
        if (moduleSpec == null || moduleSpec.isBlank()) {
            return;
        }
        int leadingDots = 0;
        while (leadingDots < moduleSpec.length() && moduleSpec.charAt(leadingDots) == '.') {
            leadingDots++;
        }
        String moduleRemainder = moduleSpec.substring(leadingDots).replace('.', '/');
        if (leadingDots > 0) {
            String baseDir = parentDir;
            for (int i = 1; i < leadingDots && !baseDir.isEmpty(); i++) {
                baseDir = extractParentDir(baseDir);
            }
            String rel = moduleRemainder.isEmpty()
                    ? baseDir
                    : (baseDir.isEmpty() ? moduleRemainder : baseDir + "/" + moduleRemainder);
            if (treeSet.contains(rel + ".py")) out.add(rel + ".py");
            if (treeSet.contains(rel + "/__init__.py")) out.add(rel + "/__init__.py");
        } else if (!moduleRemainder.isEmpty()) {
            matchPathSuffix(moduleRemainder + ".py", eligibleTreePaths, out);
            matchPathSuffix(moduleRemainder + "/__init__.py", eligibleTreePaths, out);
        }
    }

    private static void matchPathSuffix(String suffix, List<String> treePaths, Set<String> out) {
        if (suffix.isBlank()) {
            return;
        }
        String normalizedSuffix = suffix.startsWith("/") ? suffix.substring(1) : suffix;
        for (String path : treePaths) {
            if (path.equals(normalizedSuffix) || path.endsWith("/" + normalizedSuffix)) {
                out.add(path);
            }
        }
    }

    private static String normalizeRelativePath(String baseDir, String relativeSpec) {
        List<String> segments = new ArrayList<>();
        if (baseDir != null && !baseDir.isBlank()) {
            for (String s : baseDir.split("/")) {
                if (!s.isEmpty()) segments.add(s);
            }
        }
        for (String part : relativeSpec.split("/")) {
            if (part.isEmpty() || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                if (!segments.isEmpty()) {
                    segments.remove(segments.size() - 1);
                }
            } else {
                segments.add(part);
            }
        }
        return String.join("/", segments);
    }

    public List<RankedCandidate> rankTreeCandidates(
            List<String> eligibleTreePaths,
            Set<String> exactCalleePaths,
            Set<String> changedDirs,
            Set<String> changedBaseNames
    ) {
        Set<String> topRoots = changedDirs.stream()
                .map(dir -> dir.contains("/") ? dir.substring(0, dir.indexOf('/')) : dir)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toSet());

        List<RankedCandidate> ranked = new ArrayList<>(eligibleTreePaths.size());
        for (String path : eligibleTreePaths) {
            boolean exactCallee = exactCalleePaths.contains(path);
            boolean sameDir = isInChangedDirectory(path, changedDirs);
            boolean testCompanion = isTestCompanion(path, changedBaseNames);
            ranked.add(new RankedCandidate(path, exactCallee, sameDir, testCompanion));
        }

        ranked.sort(Comparator
                .comparing((RankedCandidate c) -> !c.exactCallee())
                .thenComparing(c -> !c.testCompanion())
                .thenComparing(c -> !c.sameDir())
                .thenComparing(c -> !sharesTopRoot(c.path(), topRoots))
                .thenComparing(RankedCandidate::path));

        return ranked;
    }

    private static boolean sharesTopRoot(String path, Set<String> topRoots) {
        if (topRoots.isEmpty()) {
            return true;
        }
        int slash = path.indexOf('/');
        String top = slash > 0 ? path.substring(0, slash) : "";
        return topRoots.contains(top);
    }

    public static boolean isInChangedDirectory(String path, Set<String> changedDirs) {
        String normalized = path.replace('\\', '/');
        for (String dir : changedDirs) {
            if (dir.isEmpty()) {
                if (!normalized.contains("/")) {
                    return true;
                }
            } else if (normalized.equals(dir) || normalized.startsWith(dir + "/")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTestCompanion(String path, Set<String> changedBaseNames) {
        String base = extractBaseName(path).toLowerCase(Locale.ROOT);
        for (String changed : changedBaseNames) {
            String lower = changed.toLowerCase(Locale.ROOT);
            if (base.equals(lower + "test")
                    || base.equals(lower + "tests")
                    || base.equals("test_" + lower)
                    || base.equals(lower + "_test")
                    || base.equals(lower + ".test")
                    || base.equals(lower + ".spec")) {
                return true;
            }
        }
        return false;
    }

    public Map<String, Pattern> buildImportPatterns(Set<String> changedBaseNames) {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String baseName : changedBaseNames) {
            patterns.put(baseName, Pattern.compile(
                    "(?m)\\b(?:import\\s+|from\\s+|require\\s*\\(|import\\s*\\{)[^\\r\\n]*\\b"
                            + Pattern.quote(baseName) + "\\b"
            ));
        }
        return patterns;
    }

    public Map<String, Pattern> buildSymbolPatterns(Set<String> changedSymbols) {
        Map<String, Pattern> patterns = new LinkedHashMap<>();
        for (String symbol : changedSymbols) {
            patterns.put(symbol, Pattern.compile("\\b" + Pattern.quote(symbol) + "\\b"));
        }
        return patterns;
    }

    public String findFirstMatch(String content, Map<String, Pattern> patterns) {
        for (Map.Entry<String, Pattern> entry : patterns.entrySet()) {
            if (entry.getValue().matcher(content).find()) {
                return entry.getKey();
            }
        }
        return null;
    }

    /**
     * Formats repository-context source cleanly: preserves full numbered lines for files <= 500 lines,
     * and extracts merged header + symbol-reference windows for larger files so call sites past line 500 remain visible.
     */
    public FocusedSource buildFocusedSource(
            String content,
            PatchParser patchParser,
            Map<String, Pattern> importPatterns,
            Map<String, Pattern> symbolPatterns
    ) {
        String[] lines = content.split("\r?\n");
        int totalLines = lines.length;
        if (totalLines <= MAX_FOCUSED_FULL_LINES) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < totalLines; i++) {
                sb.append(String.format("%4d | %s\n", i + 1, lines[i]));
            }
            return new FocusedSource(sb.toString(), "1-" + totalLines, false);
        }

        List<LineRange> rawRanges = new ArrayList<>();
        rawRanges.add(new LineRange(1, Math.min(HEADER_LINES_FOR_LARGE_FILES, totalLines)));

        for (int i = 0; i < totalLines; i++) {
            String line = lines[i];
            if (matchesAny(line, importPatterns) || matchesAny(line, symbolPatterns)) {
                int lineNo = i + 1;
                rawRanges.add(new LineRange(lineNo, lineNo));
            }
        }

        String formatted = patchParser.extractSurroundingContext(content, rawRanges, SURROUNDING_MATCH_LINES);
        List<LineRange> mergedWindows = mergeWindows(rawRanges, totalLines, SURROUNDING_MATCH_LINES);
        String rangeString = mergedWindows.stream()
                .map(LineRange::toString)
                .collect(Collectors.joining(", "));
        return new FocusedSource(formatted, rangeString, true);
    }

    private static boolean matchesAny(String line, Map<String, Pattern> patterns) {
        for (Pattern p : patterns.values()) {
            if (p.matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    private static List<LineRange> mergeWindows(List<LineRange> rawRanges, int totalLines, int surroundingLines) {
        List<LineRange> expanded = new ArrayList<>(rawRanges.size());
        for (LineRange r : rawRanges) {
            int s = Math.max(1, r.start() - surroundingLines);
            int e = Math.min(totalLines, r.end() + surroundingLines);
            expanded.add(new LineRange(s, e));
        }
        expanded.sort(Comparator.comparingInt(LineRange::start));

        List<LineRange> merged = new ArrayList<>();
        for (LineRange current : expanded) {
            if (merged.isEmpty()) {
                merged.add(current);
            } else {
                LineRange last = merged.get(merged.size() - 1);
                if (current.start() <= last.end() + 1) {
                    merged.set(merged.size() - 1, new LineRange(last.start(), Math.max(last.end(), current.end())));
                } else {
                    merged.add(current);
                }
            }
        }
        return merged;
    }
}
