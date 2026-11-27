package com.barberplatform.identity;

import com.barberplatform.identity.api.AccountActionPurpose;
import com.barberplatform.identity.api.ConsumePasswordLinkRequest;
import com.barberplatform.identity.api.ConsumePasswordLinkResponse;
import com.barberplatform.identity.api.ValidatePasswordLinkResponse;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class PasswordLinkService {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock businessClock;

    public PasswordLinkService(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            Clock businessClock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.businessClock = businessClock;
    }

    public ValidatePasswordLinkResponse validate(String rawToken) {
        String normalizedToken = normalizeTokenOrThrow(rawToken);
        String tokenHash = AccountPasswordRules.sha256Hex(normalizedToken);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        List<TokenRow> rows = jdbcTemplate.query("""
                SELECT t.id,
                       t.user_id,
                       t.purpose,
                       t.expires_at,
                       t.used_at,
                       u.display_name,
                       u.email,
                       u.enabled
                FROM account_action_tokens t
                JOIN users u ON u.id = t.user_id
                WHERE t.token_hash = ?
                """,
                (rs, rowNum) -> new TokenRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        AccountActionPurpose.valueOf(rs.getString("purpose")),
                        rs.getObject("expires_at", OffsetDateTime.class),
                        rs.getObject("used_at", OffsetDateTime.class),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getBoolean("enabled")
                ),
                tokenHash
        );
        if (rows.isEmpty()) {
            throw invalidOrExpiredLink();
        }
        TokenRow row = rows.getFirst();
        if (!isTokenUsable(row, now)) {
            throw invalidOrExpiredLink();
        }

        return new ValidatePasswordLinkResponse(
                true,
                row.purpose(),
                row.displayName(),
                row.email(),
                row.expiresAt()
        );
    }

    @Transactional
    public ConsumePasswordLinkResponse consume(ConsumePasswordLinkRequest request) {
        if (request == null) {
            throw invalidOrExpiredLink();
        }
        AccountPasswordRules.validateNewPassword(request.password());
        String normalizedToken = normalizeTokenOrThrow(request.token());
        String tokenHash = AccountPasswordRules.sha256Hex(normalizedToken);
        OffsetDateTime now = OffsetDateTime.now(businessClock);

        List<TokenRow> rows = jdbcTemplate.query("""
                SELECT t.id,
                       t.user_id,
                       t.purpose,
                       t.expires_at,
                       t.used_at,
                       u.display_name,
                       u.email,
                       u.enabled
                FROM account_action_tokens t
                JOIN users u ON u.id = t.user_id
                WHERE t.token_hash = ?
                FOR UPDATE OF t, u
                """,
                (rs, rowNum) -> new TokenRow(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        AccountActionPurpose.valueOf(rs.getString("purpose")),
                        rs.getObject("expires_at", OffsetDateTime.class),
                        rs.getObject("used_at", OffsetDateTime.class),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getBoolean("enabled")
                ),
                tokenHash
        );
        if (rows.isEmpty()) {
            throw invalidOrExpiredLink();
        }
        TokenRow row = rows.getFirst();
        if (!isTokenUsable(row, now)) {
            throw invalidOrExpiredLink();
        }

        int updatedToken = jdbcTemplate.update("""
                UPDATE account_action_tokens
                SET used_at = ?
                WHERE id = ? AND used_at IS NULL
                """, now, row.tokenId());
        if (updatedToken != 1) {
            throw invalidOrExpiredLink();
        }

        String passwordHash = passwordEncoder.encode(request.password());
        if (row.purpose() == AccountActionPurpose.INVITE) {
            jdbcTemplate.update("""
                    UPDATE users
                    SET password_hash = ?,
                        enabled = TRUE,
                        session_version = session_version + 1
                    WHERE id = ?
                    """, passwordHash, row.userId());
        } else {
            jdbcTemplate.update("""
                    UPDATE users
                    SET password_hash = ?,
                        session_version = session_version + 1
                    WHERE id = ?
                    """, passwordHash, row.userId());
        }

        return new ConsumePasswordLinkResponse(row.purpose(), row.email());
    }

    private static boolean isTokenUsable(TokenRow row, OffsetDateTime now) {
        if (row.usedAt() != null || !row.expiresAt().isAfter(now)) {
            return false;
        }
        if (row.purpose() == AccountActionPurpose.INVITE) {
            return !row.userEnabled();
        }
        return row.purpose() == AccountActionPurpose.PASSWORD_RESET && row.userEnabled();
    }

    private static String normalizeTokenOrThrow(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw invalidOrExpiredLink();
        }
        return rawToken.trim();
    }

    private static ApiException invalidOrExpiredLink() {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "INVALID_OR_EXPIRED_LINK",
                "Link inválido ou expirado."
        );
    }

    private record TokenRow(
            UUID tokenId,
            UUID userId,
            AccountActionPurpose purpose,
            OffsetDateTime expiresAt,
            OffsetDateTime usedAt,
            String displayName,
            String email,
            boolean userEnabled
    ) {
    }
}
