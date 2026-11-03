package com.heimdall.service.context;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class FileClassifier {

    private static final Set<String> BINARY_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "gif", "ico", "svg", "webp", "pdf",
            "zip", "tar", "gz", "tgz", "bz2", "7z", "rar",
            "exe", "dll", "so", "dylib", "class", "jar", "war", "ear",
            "pyc", "pyo", "pyd", "db", "sqlite", "sqlite3", "bin",
            "iso", "dmg", "mp4", "mp3", "mov", "avi", "woff", "woff2", "ttf", "eot"
    );

    private static final Set<String> SENSITIVE_FILENAMES = Set.of(
            ".env", ".env.local", ".env.production", ".env.development",
            "id_rsa", "id_ed25519", "id_ecdsa", "id_dsa",
            "credentials.json", "service-account.json", "auth.json",
            "secret.yaml", "secrets.yaml", "secret.yml", "secrets.yml",
            "master.key", "keystore.jks", "keystore.p12", "cert.pem", "key.pem"
    );

    private static final Pattern SENSITIVE_PATH_PATTERN = Pattern.compile(
            ".*(^|/|\\\\)(\\.aws|\\.ssh|\\.gnupg|secrets?|credentials?)(/|\\\\|$).*",
            Pattern.CASE_INSENSITIVE
    );

    public boolean isBinary(String filename) {
        if (filename == null || filename.isBlank()) {
            return false;
        }
        String ext = getExtension(filename);
        return BINARY_EXTENSIONS.contains(ext);
    }

    public boolean isSensitive(String filename) {
        if (filename == null || filename.isBlank()) {
            return false;
        }
        String normalized = filename.replace('\\', '/').toLowerCase(Locale.ROOT);
        String nameOnly = normalized.contains("/") ? normalized.substring(normalized.lastIndexOf('/') + 1) : normalized;

        if (SENSITIVE_FILENAMES.contains(nameOnly)) {
            return true;
        }
        if (nameOnly.endsWith(".pem") || nameOnly.endsWith(".key") || nameOnly.endsWith(".pfx") || nameOnly.endsWith(".jks")) {
            return true;
        }
        return SENSITIVE_PATH_PATTERN.matcher(normalized).matches();
    }

    public String detectLanguage(String filename) {
        if (filename == null || filename.isBlank()) {
            return "unknown";
        }
        String ext = getExtension(filename);
        return switch (ext) {
            case "java" -> "Java";
            case "ts", "tsx" -> "TypeScript";
            case "js", "jsx", "mjs", "cjs" -> "JavaScript";
            case "py" -> "Python";
            case "go" -> "Go";
            case "rs" -> "Rust";
            case "c", "h" -> "C";
            case "cpp", "hpp", "cc", "cxx" -> "C++";
            case "cs" -> "C#";
            case "rb" -> "Ruby";
            case "php" -> "PHP";
            case "kt", "kts" -> "Kotlin";
            case "scala" -> "Scala";
            case "swift" -> "Swift";
            case "sql" -> "SQL";
            case "json" -> "JSON";
            case "yaml", "yml" -> "YAML";
            case "xml" -> "XML";
            case "md", "markdown" -> "Markdown";
            case "html", "htm" -> "HTML";
            case "css", "scss", "sass", "less" -> "CSS";
            case "sh", "bash" -> "Shell";
            case "dockerfile" -> "Dockerfile";
            default -> {
                String name = filename.toLowerCase(Locale.ROOT);
                if (name.endsWith("dockerfile")) yield "Dockerfile";
                if (name.endsWith("makefile")) yield "Makefile";
                yield "text";
            }
        };
    }

    public String getExtension(String filename) {
        if (filename == null) {
            return "";
        }
        int lastDot = filename.lastIndexOf('.');
        int lastSlash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
        if (lastDot > lastSlash && lastDot < filename.length() - 1) {
            return filename.substring(lastDot + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }
}
