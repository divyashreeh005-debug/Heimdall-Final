package com.heimdall.service.verification;

import com.heimdall.common.AgentType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

public final class DeterministicDefectConfirmer {

    private DeterministicDefectConfirmer() {}

    private record Rule(Pattern pattern, String reason) {}

    private static final Map<String, List<Rule>> RULES = new HashMap<>();
    private static final List<String> SECURITY_CATEGORIES = List.of("SQL", "CMD", "XML", "YAML", "SECRETS", "PATH");
    private static final List<String> BUG_CATEGORIES = List.of("BUG");

    static {
        // SQL Injection Rules
        RULES.put("SQL", List.of(
                new Rule(Pattern.compile("(?i)(?:SELECT|INSERT|UPDATE|DELETE|WHERE|FROM)[^\\r\\n]*?\\{.*?\\}"),
                        "Deterministic security confirmation: Dynamic f-string SQL query detected."),
                new Rule(Pattern.compile("(?i)(?:SELECT|INSERT|UPDATE|DELETE|WHERE|FROM)[^\\r\\n]*?[\"']\\s*\\+\\s*[a-zA-Z_]\\w*"),
                        "Deterministic security confirmation: Dynamic SQL concatenation detected."),
                new Rule(Pattern.compile("(?i)(?:queryForList|queryForObject|executeQuery|createNativeQuery|jdbcTemplate\\.query)\\s*\\([^)]*\\+\\s*[a-zA-Z_]\\w*"),
                        "Deterministic security confirmation: Dynamic string concatenation detected in SQL query statement.")
        ));

        // Command Injection Rules
        RULES.put("CMD", List.of(
                new Rule(Pattern.compile("(?i)(?:Runtime\\.getRuntime\\(\\)\\.exec|ProcessBuilder|os\\.system|subprocess\\.(?:run|call|Popen))\\s*\\([^\\)]*(?:\\+|\\{.*\\})"),
                        "Deterministic security confirmation: Dynamic command execution detected.")
        ));

        // XXE & YAML Rules
        RULES.put("XML", List.of(
                new Rule(Pattern.compile("(?i)(?:ET\\.XMLParser|DocumentBuilderFactory\\.newInstance|SAXParserFactory\\.newInstance)"),
                        "Deterministic security confirmation: Unsafe XML parser detected (XXE risk).")
        ));
        RULES.put("YAML", List.of(
                new Rule(Pattern.compile("(?i)yaml\\.load\\s*\\([^,)]*\\)"),
                        "Deterministic security confirmation: Unsafe YAML load detected.")
        ));

        // Hardcoded Secrets & Tokens
        RULES.put("SECRETS", List.of(
                new Rule(Pattern.compile("(?i)(?:ghp_[a-zA-Z0-9]{36}|bearer\\s+[a-zA-Z0-9_\\-\\.]{20,}|(?:api[_-]?key|secret|password|private[_-]?key)\\s*=\\s*[\"'][^\"']{8,}[\"'])"),
                        "Deterministic security confirmation: Plaintext secret literal or authorization token pattern detected.")
        ));

        // Path Traversal
        RULES.put("PATH", List.of(
                new Rule(Pattern.compile("(?:new\\s+File|Paths\\.get|FileInputStream|FileOutputStream)\\s*\\([^)]*\\+\\s*[a-zA-Z_]\\w*"),
                        "Deterministic security confirmation: Direct path construction with dynamic parameter detected.")
        ));

        // Deterministic Bug Rules (Off-by-one loops & unvalidated math)
        RULES.put("BUG", List.of(
                new Rule(Pattern.compile("for\\s*\\(\\s*(?:int\\s+)?(\\w+)\\s*=\\s*0\\s*;\\s*\\1\\s*<=\\s*(?:[a-zA-Z0-9_.]+\\.)?(?:length|size\\(\\))\\s*;"),
                        "Deterministic syntactic confirmation: 0-indexed loop boundary condition uses '<=' with array/collection length, causing ArrayIndexOutOfBoundsException."),
                new Rule(Pattern.compile("for\\s*\\(\\s*(?:int\\s+)?(\\w+)\\s*=\\s*(?:[a-zA-Z0-9_.]+\\.)?(?:length|size\\(\\))\\s*;\\s*\\1\\s*>=\\s*0\\s*;"),
                        "Deterministic syntactic confirmation: Reverse loop initializes index to 'length' instead of 'length - 1', causing ArrayIndexOutOfBoundsException on first iteration."),
                new Rule(Pattern.compile("(?i)(?:price|total|amount|cost)\\s*[-+*/]\\s*\\(.*discount.*\\)"),
                        "Deterministic confirmation: Math calculation using an unvalidated variable.")
        ));
    }

    public record Confirmation(VerificationMethod method, String reason) {}

    public static Optional<Confirmation> confirm(AgentType agentType, String title, String evidenceSnippet, String fileContent) {
        if (evidenceSnippet == null || evidenceSnippet.isBlank()) {
            return Optional.empty();
        }

        String target = evidenceSnippet;
        String normalizedEvidence = evidenceSnippet.replaceAll("\\s+", " ").trim();

        // 1. Security confirmation via pluggable rule categories
        if (agentType == AgentType.SECURITY || (title != null && containsSecurityKeyword(title))) {
            Optional<Confirmation> match = matchCategories(
                    SECURITY_CATEGORIES, target, normalizedEvidence,
                    VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION
            );
            if (match.isPresent()) {
                return match;
            }
        }

        // 2. Bug confirmation via pluggable rule categories
        if (agentType == AgentType.BUG || (title != null && containsBugKeyword(title))) {
            Optional<Confirmation> match = matchCategories(
                    BUG_CATEGORIES, target, normalizedEvidence,
                    VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION
            );
            if (match.isPresent()) {
                return match;
            }
        }

        return Optional.empty();
    }

    private static Optional<Confirmation> matchCategories(
            List<String> categories,
            String target,
            String normalizedEvidence,
            VerificationMethod method
    ) {
        for (String category : categories) {
            List<Rule> rules = RULES.getOrDefault(category, List.of());
            for (Rule rule : rules) {
                if (rule.pattern().matcher(target).find() || rule.pattern().matcher(normalizedEvidence).find()) {
                    return Optional.of(new Confirmation(method, rule.reason()));
                }
            }
        }
        return Optional.empty();
    }

    private static boolean containsSecurityKeyword(String title) {
        String lower = title.toLowerCase();
        return lower.contains("sql") || lower.contains("injection") || lower.contains("secret")
                || lower.contains("token") || lower.contains("path traversal") || lower.contains("command injection")
                || lower.contains("xxe") || lower.contains("xml") || lower.contains("yaml");
    }

    private static boolean containsBugKeyword(String title) {
        String lower = title.toLowerCase();
        return lower.contains("off-by-one") || lower.contains("boundary") || lower.contains("loop")
                || lower.contains("arrayindexoutofbounds") || lower.contains("null");
    }
}
