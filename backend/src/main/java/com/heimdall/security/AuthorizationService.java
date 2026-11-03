package com.heimdall.security;

import com.heimdall.persistence.repository.RepositoryRepository;
import com.heimdall.persistence.repository.UserGitHubInstallationRepository;
import java.util.Objects;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class AuthorizationService {
    private final UserGitHubInstallationRepository installations;
    private final RepositoryRepository repositories;

    public AuthorizationService(UserGitHubInstallationRepository installations, RepositoryRepository repositories) {
        this.installations = installations;
        this.repositories = repositories;
    }

    public void checkRepositoryAccess(String repositoryFullName) {
        Objects.requireNonNull(repositoryFullName, "repositoryFullName must not be null");
        HeimdallUserPrincipal principal = getCurrentPrincipal();
        if (principal == null || principal.getUserId() == null) {
            throw new AuthenticationCredentialsNotFoundException("Authentication required to access repository data");
        }
        if (principal.isSuperAdmin()) return;
        boolean allowed = installations.findByUserIdAndStatus(principal.getUserId(), "ACTIVE").stream()
                .anyMatch(link -> repositories.findByInstallationIdAndActiveTrue(link.getInstallationId()).stream()
                        .anyMatch(repo -> repo.getFullName().equalsIgnoreCase(repositoryFullName)));
        if (!allowed) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Resource not found");
    }

    public boolean canAccessRepository(String repositoryFullName) {
        try { checkRepositoryAccess(repositoryFullName); return true; }
        catch (Exception ex) { return false; }
    }

    public boolean canAccessJob(java.util.UUID requestedByUserId, String repositoryFullName) {
        HeimdallUserPrincipal principal = getCurrentPrincipal();
        if (principal == null || principal.getUserId() == null) return false;
        if (requestedByUserId != null && !requestedByUserId.equals(principal.getUserId())) return false;
        return canAccessRepository(repositoryFullName);
    }

    public HeimdallUserPrincipal getCurrentPrincipal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && auth.getPrincipal() instanceof HeimdallUserPrincipal principal) return principal;
        return null;
    }

    /** Development bypasses are deliberately not supported by the authorization service. */
    public boolean isDevMode() { return false; }
}
