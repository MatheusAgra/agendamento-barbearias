package com.barberplatform.identity;

import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AccountPasswordService {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;

    public AccountPasswordService(JdbcTemplate jdbcTemplate, PasswordEncoder passwordEncoder) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public AccountPrincipal changeOwnPassword(
            UUID userId,
            String currentPassword,
            String newPassword
    ) {
        List<UserCredentialsRow> rows = jdbcTemplate.query("""
                SELECT id, email, display_name, password_hash, role, enabled, session_version
                FROM users
                WHERE id = ?
                FOR UPDATE
                """,
                (rs, rowNum) -> new UserCredentialsRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("email"),
                        rs.getString("display_name"),
                        rs.getString("password_hash"),
                        AccountRole.valueOf(rs.getString("role")),
                        rs.getBoolean("enabled"),
                        rs.getLong("session_version")
                ),
                userId
        );
        if (rows.isEmpty() || !rows.getFirst().enabled()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Sessão inválida.");
        }
        UserCredentialsRow user = rows.getFirst();

        if (!AccountPasswordRules.isWithinBcryptLimit(currentPassword)
                || !passwordEncoder.matches(currentPassword, user.passwordHash())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_CURRENT_PASSWORD",
                    "A senha atual informada está incorreta."
            );
        }

        AccountPasswordRules.validateNewPassword(newPassword);

        long nextSessionVersion = user.sessionVersion() + 1;
        String newPasswordHash = passwordEncoder.encode(newPassword);
        jdbcTemplate.update("""
                UPDATE users
                SET password_hash = ?,
                    session_version = ?
                WHERE id = ?
                """, newPasswordHash, nextSessionVersion, user.id());

        return new AccountPrincipal(
                user.id(),
                user.email(),
                user.displayName(),
                user.role(),
                user.enabled(),
                null,
                nextSessionVersion
        );
    }

    private record UserCredentialsRow(
            UUID id,
            String email,
            String displayName,
            String passwordHash,
            AccountRole role,
            boolean enabled,
            long sessionVersion
    ) {
    }
}
