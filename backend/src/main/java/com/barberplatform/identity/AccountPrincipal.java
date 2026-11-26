package com.barberplatform.identity;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public final class AccountPrincipal implements UserDetails, CredentialsContainer, Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID id;
    private final String email;
    private final String displayName;
    private final AccountRole role;
    private final boolean enabled;
    private final long sessionVersion;
    private String passwordHash;

    public AccountPrincipal(
            UUID id,
            String email,
            String displayName,
            AccountRole role,
            boolean enabled,
            String passwordHash
    ) {
        this(id, email, displayName, role, enabled, passwordHash, 1L);
    }

    public AccountPrincipal(
            UUID id,
            String email,
            String displayName,
            AccountRole role,
            boolean enabled,
            String passwordHash,
            long sessionVersion
    ) {
        this.id = id;
        this.email = email;
        this.displayName = displayName;
        this.role = role;
        this.enabled = enabled;
        this.passwordHash = passwordHash;
        this.sessionVersion = sessionVersion;
    }

    public UUID id() {
        return id;
    }

    public String email() {
        return email;
    }

    public String displayName() {
        return displayName;
    }

    public AccountRole role() {
        return role;
    }

    public long sessionVersion() {
        return sessionVersion;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
