package com.heimdall.common;

public enum ChangeType {
    ADDED,
    MODIFIED,
    RENAMED,
    DELETED,
    COPIED,
    UNKNOWN;

    public static ChangeType fromGitHubStatus(String status) {
        if (status == null) {
            return UNKNOWN;
        }
        return switch (status.toLowerCase()) {
            case "added" -> ADDED;
            case "modified", "changed" -> MODIFIED;
            case "renamed" -> RENAMED;
            case "removed", "deleted" -> DELETED;
            case "copied" -> COPIED;
            default -> UNKNOWN;
        };
    }
}
