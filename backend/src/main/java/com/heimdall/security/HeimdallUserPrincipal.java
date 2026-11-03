package com.heimdall.security;

import java.io.Serializable;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public class HeimdallUserPrincipal implements Serializable {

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
