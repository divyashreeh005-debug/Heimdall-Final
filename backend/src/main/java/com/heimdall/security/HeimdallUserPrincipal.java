package com.heimdall.security;

import java.io.Serializable;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class HeimdallUserPrincipal implements Serializable, java.security.Principal {

    private final UUID userId;
    private final String username;
    private final Set<String> authorizedRepositories;
    private final boolean isSuperAdmin;

    public HeimdallUserPrincipal(String username, Set<String> authorizedRepositories, boolean isSuperAdmin) {
        this(null, username, authorizedRepositories, isSuperAdmin);
    }

    public HeimdallUserPrincipal(UUID userId, String username, Set<String> authorizedRepositories, boolean isSuperAdmin) {
        this.userId = userId;
        this.username = Objects.requireNonNull(username, "username must not be null");
        this.isSuperAdmin = isSuperAdmin;
        if (authorizedRepositories == null || authorizedRepositories.isEmpty()) {
            this.authorizedRepositories = Collections.emptySet();
        } else {
            this.authorizedRepositories = authorizedRepositories.stream()
                    .map(String::toLowerCase)
                    .collect(Collectors.toUnmodifiableSet());
        }
    }

    /**
     * Implemented so that Spring Session's {@code JdbcIndexedSessionRepository}
     * uses this short identifier when populating SPRING_SESSION.PRINCIPAL_NAME
     * (VARCHAR(100)) instead of falling back to toString(), which includes
     * the full repository list and exceeds the column width.
     */
    @Override
    public String getName() {
        return username;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getUsername() {
        return username;
    }

    public Set<String> getAuthorizedRepositories() {
        return authorizedRepositories;
    }

    public boolean isSuperAdmin() {
        return isSuperAdmin;
    }

    public boolean canAccessRepository(String repositoryFullName) {
        if (isSuperAdmin || authorizedRepositories.contains("*")) {
            return true;
        }
        if (repositoryFullName == null) {
            return false;
        }
        return authorizedRepositories.contains(repositoryFullName.toLowerCase());
    }

    @Override
    public String toString() {
        return "HeimdallUserPrincipal{" +
                "userId=" + userId +
                ", username='" + username + '\'' +
                ", isSuperAdmin=" + isSuperAdmin +
                ", repos=" + authorizedRepositories +
                '}';
    }
}