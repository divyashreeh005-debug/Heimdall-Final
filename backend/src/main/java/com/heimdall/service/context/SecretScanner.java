package com.heimdall.service.context;

import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class SecretScanner {

    private static final Pattern SECRET_PATTERN = Pattern.compile(
            "(?i)(?:ghp_[a-zA-Z0-9]{36}|github_pat_[a-zA-Z0-9_]{82}|AKIA[0-9A-Z]{16}|-----BEGIN RSA PRIVATE KEY-----)"
    );

    public boolean containsSecrets(String content) {
        if (content == null) {
            return false;
        }
        return SECRET_PATTERN.matcher(content).find();
    }
}
