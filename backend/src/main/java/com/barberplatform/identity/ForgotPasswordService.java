package com.barberplatform.identity;

import com.barberplatform.identity.api.AccountActionPurpose;
import com.barberplatform.identity.api.ActionLinkResponse;
import com.barberplatform.shared.notifications.NotificationDispatchPort;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class ForgotPasswordService {

    private final JdbcTemplate jdbcTemplate;
    private final Clock businessClock;
    private final NotificationDispatchPort notifications;
    private final String publicBaseUrl;

    public ForgotPasswordService(
            JdbcTemplate jdbcTemplate,
            Clock businessClock,
            NotificationDispatchPort notifications,
            @Value("${app.public-base-url}") String publicBaseUrl
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.businessClock = businessClock;
        this.notifications = notifications;
        this.publicBaseUrl = publicBaseUrl.replaceFirst("/+$", "");
    }

    @Transactional
    public void requestReset(String rawEmail) {
        String email = AccountPasswordRules.normalizeEmail(rawEmail);
        List<RecoveryAccount> accounts = jdbcTemplate.query("""
                SELECT id, display_name
                FROM users
                WHERE LOWER(email) = ? AND enabled
                FOR UPDATE
                """, (rs, rowNum) -> new RecoveryAccount(
                rs.getObject("id", UUID.class),
                rs.getString("display_name")
        ), email);
        if (accounts.isEmpty()) {
            return;
        }

        RecoveryAccount account = accounts.getFirst();
        jdbcTemplate.update("""
                DELETE FROM account_action_tokens
                WHERE user_id = ? AND purpose = 'PASSWORD_RESET' AND used_at IS NULL
                """, account.id());
        issueAndNotify(account.id(), null, null, account.displayName(), email, AccountActionPurpose.PASSWORD_RESET, 2);
    }

    @Transactional
    public ActionLinkResponse issueAndNotify(
            UUID userId,
            UUID actorId,
            UUID barbershopId,
            String name,
            String email,
            AccountActionPurpose purpose,
            int validityHours
    ) {
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        OffsetDateTime expiresAt = now.plusHours(validityHours);
        String rawToken = AccountPasswordRules.generateToken();

        jdbcTemplate.update("""
                INSERT INTO account_action_tokens (
                    id, user_id, token_hash, purpose, expires_at, created_by_user_id, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(), userId, AccountPasswordRules.sha256Hex(rawToken), purpose.name(),
                expiresAt, actorId, now
        );

        String path = "/set-password?token=" + rawToken;
        boolean invite = purpose == AccountActionPurpose.INVITE;
        String subject = invite ? "Convite para acessar sua barbearia" : "Redefinição de senha";
        String instructions = invite ? "Defina sua senha para ativar sua conta" : "Redefina sua senha";
        notifications.sendEmail(
                barbershopId, null, invite ? "STAFF_INVITE" : "PASSWORD_RESET",
                name, email, subject,
                "Olá, " + name + ". " + instructions + " pelo link: " + publicBaseUrl + path
        );

        return new ActionLinkResponse(path, purpose, expiresAt);
    }

    private record RecoveryAccount(UUID id, String displayName) {
    }
}
