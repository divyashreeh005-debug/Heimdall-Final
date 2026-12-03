package com.heimdall.service.verification;

import com.heimdall.common.AgentType;
import java.util.Optional;
import java.util.regex.Pattern;

public final class DeterministicDefectConfirmer {

    private DeterministicDefectConfirmer() {}

    // SQL Injection: Dynamic concatenation in SQL query strings
    private static final Pattern SQL_KEYWORD_CONCAT = Pattern.compile(
            "(?i)(?:SELECT|INSERT|UPDATE|DELETE|WHERE|FROM)[^\\r\\n]*?[\"']\\s*\\+\\s*[a-zA-Z_]\\w*"
    );

    private static final Pattern SQL_QUERY_CALL_CONCAT = Pattern.compile(
            "(?i)(?:queryForList|queryForObject|executeQuery|createNativeQuery|jdbcTemplate\\.query)\\s*\\([^)]*\\+\\s*[a-zA-Z_]\\w*"
    );

    // Hardcoded secrets & tokens
    private static final Pattern HARDCODED_SECRETS = Pattern.compile(
            "(?i)(?:ghp_[a-zA-Z0-9]{36}|bearer\\s+[a-zA-Z0-9_\\-\\.]{20,}|(?:api[_-]?key|secret|password|private[_-]?key)\\s*=\\s*[\"'][^\"']{8,}[\"'])"
    );

    // Path traversal: Dynamic file resolution
    private static final Pattern PATH_TRAVERSAL = Pattern.compile(
            "(?:new\\s+File|Paths\\.get|FileInputStream|FileOutputStream)\\s*\\([^)]*\\+\\s*[a-zA-Z_]\\w*"
    );

    // Command injection
    private static final Pattern COMMAND_INJECTION = Pattern.compile(
            "(?:Runtime\\.getRuntime\\(\\)\\.exec|new\\s+ProcessBuilder)\\s*\\([^)]*\\+\\s*[a-zA-Z_]\\w*"
    );

    // Off-by-one loop conditions:
    // 1) 0-indexed for loop with <= length/size()
    private static final Pattern OFF_BY_ONE_FOR_LOOP = Pattern.compile(
            "for\\s*\\(\\s*(?:int\\s+)?(\\w+)\\s*=\\s*0\\s*;\\s*\\1\\s*<=\\s*(?:[a-zA-Z0-9_.]+\\.)?(?:length|size\\(\\))\\s*;"
    );

    // 2) Loop starting at length instead of length - 1
    private static final Pattern OFF_BY_ONE_REVERSE_LOOP = Pattern.compile(
            "for\\s*\\(\\s*(?:int\\s+)?(\\w+)\\s*=\\s*(?:[a-zA-Z0-9_.]+\\.)?(?:length|size\\(\\))\\s*;\\s*\\1\\s*>=\\s*0\\s*;"
    );

    // Math logic bug: Price calculation without validation
    private static final Pattern MATH_LOGIC_BUG = Pattern.compile(
            "(?i)(?:price|total|amount|cost)\\s*[-+*/]\\s*\\(.*discount.*\\)"
    );

    public record Confirmation(VerificationMethod method, String reason) {}

    public static Optional<Confirmation> confirm(AgentType agentType, String title, String evidenceSnippet, String fileContent) {
        if (evidenceSnippet == null || evidenceSnippet.isBlank()) {
            return Optional.empty();
        }

        String target = evidenceSnippet;
        String normalizedEvidence = evidenceSnippet.replaceAll("\\s+", " ").trim();

        // 1. Security confirmation
        if (agentType == AgentType.SECURITY || (title != null && containsSecurityKeyword(title))) {
            if (SQL_KEYWORD_CONCAT.matcher(target).find() || SQL_KEYWORD_CONCAT.matcher(normalizedEvidence).find()
                    || SQL_QUERY_CALL_CONCAT.matcher(target).find() || SQL_QUERY_CALL_CONCAT.matcher(normalizedEvidence).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION,
                        "Deterministic security confirmation: Dynamic string concatenation detected in SQL query statement."
                ));
            }

            if (HARDCODED_SECRETS.matcher(target).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION,
                        "Deterministic security confirmation: Plaintext secret literal or authorization token pattern detected."
                ));
            }

            if (PATH_TRAVERSAL.matcher(target).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION,
                        "Deterministic security confirmation: Direct path construction with dynamic parameter detected."
                ));
            }

            if (COMMAND_INJECTION.matcher(target).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SECURITY_PATTERN_CONFIRMATION,
                        "Deterministic security confirmation: Process execution argument constructed with dynamic string."
                ));
            }
        }

        // 2. Bug confirmation
        if (agentType == AgentType.BUG || (title != null && containsBugKeyword(title))) {
            if (OFF_BY_ONE_FOR_LOOP.matcher(target).find() || OFF_BY_ONE_FOR_LOOP.matcher(normalizedEvidence).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                        "Deterministic syntactic confirmation: 0-indexed loop boundary condition uses '<=' with array/collection length, causing ArrayIndexOutOfBoundsException."
                ));
            }

            if (OFF_BY_ONE_REVERSE_LOOP.matcher(target).find() || OFF_BY_ONE_REVERSE_LOOP.matcher(normalizedEvidence).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                        "Deterministic syntactic confirmation: Reverse loop initializes index to 'length' instead of 'length - 1', causing ArrayIndexOutOfBoundsException on first iteration."
                ));
            }

            if (MATH_LOGIC_BUG.matcher(target).find() || MATH_LOGIC_BUG.matcher(normalizedEvidence).find()) {
                return Optional.of(new Confirmation(
                        VerificationMethod.DETERMINISTIC_SYNTACTIC_CONFIRMATION,
                        "Deterministic confirmation: Math calculation using an unvalidated variable."
                ));
            }
        }

        return Optional.empty();
    }

    private static boolean containsSecurityKeyword(String title) {
        String lower = title.toLowerCase();
        return lower.contains("sql") || lower.contains("injection") || lower.contains("secret")
                || lower.contains("token") || lower.contains("path traversal") || lower.contains("command injection");
    }

    private static boolean containsBugKeyword(String title) {
        String lower = title.toLowerCase();
        return lower.contains("off-by-one") || lower.contains("boundary") || lower.contains("loop")
                || lower.contains("arrayindexoutofbounds") || lower.contains("null");
    }
}
