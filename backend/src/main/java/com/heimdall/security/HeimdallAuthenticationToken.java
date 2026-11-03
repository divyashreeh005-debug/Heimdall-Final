
package com.heimdall.security;

import java.util.Collection;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

public class HeimdallAuthenticationToken extends AbstractAuthenticationToken {

    private final HeimdallUserPrincipal principal;

    public HeimdallAuthenticationToken(HeimdallUserPrincipal principal) {
        super(createAuthorities(principal));
        this.principal = principal;
        setAuthenticated(true);
    }

    private static Collection<? extends GrantedAuthority> createAuthorities(
            HeimdallUserPrincipal principal) {
        if (principal.isSuperAdmin()) {
            return List.of(
                    new SimpleGrantedAuthority("ROLE_ADMIN"),
                    new SimpleGrantedAuthority("ROLE_USER")
            );
        }
        return List.of(new SimpleGrantedAuthority("ROLE_USER"));
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public HeimdallUserPrincipal getPrincipal() {
        return principal;
    }

    @Override
    public String getName() {
        return principal.getUsername();
    }
}
