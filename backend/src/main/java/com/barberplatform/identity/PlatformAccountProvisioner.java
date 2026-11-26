package com.barberplatform.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class PlatformAccountProvisioner {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public PlatformAccountProvisioner(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    public UUID provision(String email, String displayName, String rawPassword, AccountRole role) {
        if (role != AccountRole.PLATFORM_OWNER && role != AccountRole.PLATFORM_MANAGER) {
            throw new IllegalArgumentException("Only platform accounts can be provisioned with this command");
        }
        if (email == null || email.isBlank() || email.trim().length() > 320
                || !EMAIL_PATTERN.matcher(email.trim()).matches()) {
            throw new IllegalArgumentException("PLATFORM_USER_EMAIL must be a valid email address of at most 320 characters");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        if (displayName == null || displayName.isBlank() || displayName.trim().length() > 160) {
            throw new IllegalArgumentException("PLATFORM_USER_NAME must be non-empty and at most 160 characters");
        }
        if (rawPassword == null || rawPassword.isBlank()
                || rawPassword.codePointCount(0, rawPassword.length()) < 12
                || rawPassword.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(
                    "PLATFORM_USER_PASSWORD must contain at least 12 characters and at most 72 UTF-8 bytes"
            );
        }
        String normalizedName = displayName.trim();

        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                        INSERT INTO users (id, email, display_name, password_hash, role, enabled)
                        VALUES (?, ?, ?, ?, ?, TRUE)
                        """,
                id,
                normalizedEmail,
                normalizedName,
                passwordEncoder.encode(rawPassword),
                role.name()
        );
        return id;
    }
}
