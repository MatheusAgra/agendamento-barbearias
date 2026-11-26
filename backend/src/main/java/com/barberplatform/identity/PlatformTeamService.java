package com.barberplatform.identity;

import com.barberplatform.identity.api.AccountActionPurpose;
import com.barberplatform.identity.api.ActionLinkResponse;
import com.barberplatform.identity.api.CreateManagerRequest;
import com.barberplatform.identity.api.CreateManagerResponse;
import com.barberplatform.identity.api.PlatformMemberResponse;
import com.barberplatform.identity.api.PlatformMemberStatus;
import com.barberplatform.identity.api.TeamListResponse;
import com.barberplatform.shared.api.ApiException;
import org.springframework.dao.DuplicateKeyException;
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
public class PlatformTeamService {

    private static final long TOKEN_TTL_HOURS = 24L;

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final Clock businessClock;

    public PlatformTeamService(
            JdbcTemplate jdbcTemplate,
            PasswordEncoder passwordEncoder,
            Clock businessClock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.businessClock = businessClock;
    }

    public TeamListResponse listTeam() {
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        List<PlatformMemberResponse> items = jdbcTemplate.query("""
                SELECT u.id,
                       u.display_name,
                       u.email,
                       u.role,
                       u.enabled,
                       u.created_at,
                       EXISTS (
                           SELECT 1
                           FROM account_action_tokens t
                           WHERE t.user_id = u.id
                             AND t.purpose = 'INVITE'
                             AND t.used_at IS NULL
                             AND t.expires_at > ?
                       ) AS has_pending_invite
                FROM users u
                WHERE u.role IN ('PLATFORM_OWNER', 'PLATFORM_MANAGER')
                ORDER BY u.created_at ASC, u.id ASC
                """,
                (rs, rowNum) -> {
                    boolean enabled = rs.getBoolean("enabled");
                    boolean hasPendingInvite = rs.getBoolean("has_pending_invite");
                    PlatformMemberStatus status = resolveStatus(enabled, hasPendingInvite);
                    return new PlatformMemberResponse(
                            rs.getObject("id", UUID.class).toString(),
                            rs.getString("display_name"),
                            rs.getString("email"),
                            AccountRole.valueOf(rs.getString("role")),
                            enabled,
                            status,
                            rs.getObject("created_at", OffsetDateTime.class)
                    );
                },
                now
        );
        return new TeamListResponse(items);
    }

    @Transactional
    public CreateManagerResponse createManager(AccountPrincipal actor, CreateManagerRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Informe nome e e-mail do gerente.");
        }
        String normalizedName = AccountPasswordRules.normalizeName(request.name());
        String normalizedEmail = AccountPasswordRules.normalizeEmail(request.email());

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        UUID memberId = UUID.randomUUID();
        String unusablePasswordHash = passwordEncoder.encode(AccountPasswordRules.generateToken());

        try {
            jdbcTemplate.update("""
                    INSERT INTO users (id, email, display_name, password_hash, role, enabled, session_version, created_at)
                    VALUES (?, ?, ?, ?, ?, FALSE, 1, ?)
                    """,
                    memberId,
                    normalizedEmail,
                    normalizedName,
                    unusablePasswordHash,
                    AccountRole.PLATFORM_MANAGER.name(),
                    now
            );
        } catch (DuplicateKeyException exception) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "EMAIL_ALREADY_EXISTS",
                    "Já existe uma conta cadastrada com este e-mail."
            );
        }

        ActionLinkResponse actionLink = issueToken(memberId, actor.id(), AccountActionPurpose.INVITE, now);
        PlatformMemberResponse member = new PlatformMemberResponse(
                memberId.toString(),
                normalizedName,
                normalizedEmail,
                AccountRole.PLATFORM_MANAGER,
                false,
                PlatformMemberStatus.PENDING_INVITE,
                now
        );

        recordAuditIfPresent(
                actor,
                "TEAM_MANAGER_CREATED",
                memberId,
                "NONE",
                PlatformMemberStatus.PENDING_INVITE.name(),
                "Cadastro de gerente da plataforma",
                now
        );

        return new CreateManagerResponse(member, actionLink);
    }

    @Transactional
    public PlatformMemberResponse disableMember(AccountPrincipal actor, UUID targetId) {
        if (actor.id().equals(targetId)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "CANNOT_DISABLE_SELF",
                    "Você não pode desativar a própria conta."
            );
        }

        PlatformUserRow target = lockPlatformMember(targetId);
        if (target.role() == AccountRole.PLATFORM_OWNER && target.enabled()) {
            List<UUID> activeOwnerIds = jdbcTemplate.queryForList("""
                    SELECT id
                    FROM users
                    WHERE role = 'PLATFORM_OWNER' AND enabled = TRUE
                    FOR UPDATE
                    """, UUID.class);
            if (activeOwnerIds.size() <= 1) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "LAST_PLATFORM_OWNER",
                        "Não é possível desativar o último dono ativo da plataforma."
                );
            }
        }

        jdbcTemplate.update("""
                UPDATE users
                SET enabled = FALSE,
                    session_version = session_version + 1
                WHERE id = ?
                """, targetId);
        jdbcTemplate.update("""
                DELETE FROM account_action_tokens
                WHERE user_id = ? AND used_at IS NULL
                """, targetId);

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        recordAuditIfPresent(
                actor,
                "TEAM_MEMBER_DISABLED",
                targetId,
                target.enabled() ? PlatformMemberStatus.ACTIVE.name() : PlatformMemberStatus.DISABLED.name(),
                PlatformMemberStatus.DISABLED.name(),
                "Desativação de conta da plataforma",
                now
        );

        return new PlatformMemberResponse(
                target.id().toString(),
                target.displayName(),
                target.email(),
                target.role(),
                false,
                PlatformMemberStatus.DISABLED,
                target.createdAt()
        );
    }

    @Transactional
    public PlatformMemberResponse enableMember(AccountPrincipal actor, UUID targetId) {
        PlatformUserRow target = lockPlatformMember(targetId);

        jdbcTemplate.update("""
                UPDATE users
                SET enabled = TRUE
                WHERE id = ?
                """, targetId);

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        recordAuditIfPresent(
                actor,
                "TEAM_MEMBER_ENABLED",
                targetId,
                target.enabled() ? PlatformMemberStatus.ACTIVE.name() : PlatformMemberStatus.DISABLED.name(),
                PlatformMemberStatus.ACTIVE.name(),
                "Reativação de conta da plataforma",
                now
        );

        return new PlatformMemberResponse(
                target.id().toString(),
                target.displayName(),
                target.email(),
                target.role(),
                true,
                PlatformMemberStatus.ACTIVE,
                target.createdAt()
        );
    }

    @Transactional
    public ActionLinkResponse issueResetLink(AccountPrincipal actor, UUID targetId) {
        PlatformUserRow target = lockPlatformMember(targetId);

        jdbcTemplate.update("""
                DELETE FROM account_action_tokens
                WHERE user_id = ? AND used_at IS NULL
                """, targetId);

        boolean hasConsumedInvite = Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM account_action_tokens
                    WHERE user_id = ?
                      AND purpose = 'INVITE'
                      AND used_at IS NOT NULL
                )
                """, Boolean.class, targetId));

        AccountActionPurpose purpose = (!target.enabled() && !hasConsumedInvite)
                ? AccountActionPurpose.INVITE
                : AccountActionPurpose.PASSWORD_RESET;

        OffsetDateTime now = OffsetDateTime.now(businessClock);
        ActionLinkResponse actionLink = issueToken(targetId, actor.id(), purpose, now);

        recordAuditIfPresent(
                actor,
                "TEAM_RESET_LINK_ISSUED",
                targetId,
                target.enabled() ? PlatformMemberStatus.ACTIVE.name() : PlatformMemberStatus.PENDING_INVITE.name(),
                purpose.name(),
                "Emissão de link temporário de senha",
                now
        );

        return actionLink;
    }

    private ActionLinkResponse issueToken(
            UUID userId,
            UUID actorId,
            AccountActionPurpose purpose,
            OffsetDateTime now
    ) {
        String rawToken = AccountPasswordRules.generateToken();
        String tokenHash = AccountPasswordRules.sha256Hex(rawToken);
        OffsetDateTime expiresAt = now.plusHours(TOKEN_TTL_HOURS);

        jdbcTemplate.update("""
                INSERT INTO account_action_tokens (
                    id, user_id, token_hash, purpose, expires_at, created_by_user_id, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                userId,
                tokenHash,
                purpose.name(),
                expiresAt,
                actorId,
                now
        );

        return new ActionLinkResponse("/set-password?token=" + rawToken, purpose, expiresAt);
    }

    private PlatformUserRow lockPlatformMember(UUID targetId) {
        List<PlatformUserRow> rows = jdbcTemplate.query("""
                SELECT id, display_name, email, role, enabled, created_at
                FROM users
                WHERE id = ?
                  AND role IN ('PLATFORM_OWNER', 'PLATFORM_MANAGER')
                FOR UPDATE
                """,
                (rs, rowNum) -> new PlatformUserRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        AccountRole.valueOf(rs.getString("role")),
                        rs.getBoolean("enabled"),
                        rs.getObject("created_at", OffsetDateTime.class)
                ),
                targetId
        );
        if (rows.isEmpty()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "MEMBER_NOT_FOUND",
                    "Membro da plataforma não encontrado."
            );
        }
        return rows.getFirst();
    }

    private void recordAuditIfPresent(
            AccountPrincipal actor,
            String actionType,
            UUID targetId,
            String previousState,
            String newState,
            String reason,
            OffsetDateTime now
    ) {
        Boolean canAuditTeamActions = jdbcTemplate.queryForObject("""
                SELECT to_regclass('platform_audit_logs') IS NOT NULL
                   AND NOT EXISTS (
                       SELECT 1
                       FROM pg_constraint c
                       WHERE c.conrelid = to_regclass('platform_audit_logs')
                         AND c.conname = 'platform_audit_logs_action_type_allowed'
                         AND pg_get_constraintdef(c.oid) NOT LIKE '%' || ? || '%'
                   )
                """, Boolean.class, actionType);
        if (!Boolean.TRUE.equals(canAuditTeamActions)) {
            return;
        }
        jdbcTemplate.update("""
                INSERT INTO platform_audit_logs (
                    id, actor_user_id, actor_name, actor_email, actor_role,
                    action_type, target_type, target_id, barbershop_id,
                    reason, previous_state, new_state, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                UUID.randomUUID(),
                actor.id(),
                actor.displayName(),
                actor.email(),
                actor.role().name(),
                actionType,
                "platform_user",
                targetId,
                null,
                reason,
                previousState,
                newState,
                now
        );
    }

    private static PlatformMemberStatus resolveStatus(boolean enabled, boolean hasPendingInvite) {
        if (enabled) {
            return PlatformMemberStatus.ACTIVE;
        }
        if (hasPendingInvite) {
            return PlatformMemberStatus.PENDING_INVITE;
        }
        return PlatformMemberStatus.DISABLED;
    }

    private record PlatformUserRow(
            UUID id,
            String displayName,
            String email,
            AccountRole role,
            boolean enabled,
            OffsetDateTime createdAt
    ) {
    }
}
