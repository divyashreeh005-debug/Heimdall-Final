package com.heimdall.common;

public enum ContextFileStatus {
    RETRIEVED,
    DIFF_ONLY,
    EXCLUDED_BINARY,
    EXCLUDED_SENSITIVE,
    EXCLUDED_TOO_LARGE,
    EXCLUDED_UNSUPPORTED,
    FETCH_FAILED,
    REPOSITORY_CONTEXT
}
