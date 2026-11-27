package com.barberplatform.barbershops;

import com.barberplatform.barbershops.api.BarbershopStaffListResponse;
import com.barberplatform.barbershops.api.BarbershopStaffMemberResponse;
import com.barberplatform.barbershops.api.CreateBarbershopManagerRequest;
import com.barberplatform.barbershops.api.CreateBarbershopStaffResponse;
import com.barberplatform.barbershops.api.EnableBarberAccountRequest;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import com.barberplatform.identity.ForgotPasswordService;
import com.barberplatform.identity.api.AccountActionPurpose;
import com.barberplatform.identity.api.ActionLinkResponse;
import com.barberplatform.identity.api.PlatformMemberStatus;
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
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class BarbershopStaffService {

    private static final int STAFF_LINK_VALIDITY_HOURS = 24;
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final String SELECT_MEMBERS = """
            SELECT u.id, u.display_name, u.email, m.role, m.barber_id, b.name AS barber_name,
                   u.enabled, m.created_at,
                   EXISTS (
                       SELECT 1
                       FROM account_action_tokens t
                       WHERE t.user_id = u.id AND t.purpose = 'INVITE'
                         AND t.used_at IS NULL AND t.expires_at > ?
                   ) AS pending_invite
            FROM barbershop_memberships m
            JOIN users u ON u.id = m.user_id
            LEFT JOIN barbershop_barbers b ON b.id = m.barber_id AND b.barbershop_id = m.barbershop_id
            WHERE m.barbershop_id = ?
            """;

    private final JdbcTemplate jdbcTemplate;
    private final BarbershopAccessResolver accessResolver;
    private final PasswordEncoder passwordEncoder;
    private final ForgotPasswordService passwordRecovery;
    private final Clock businessClock;

    public BarbershopStaffService(
            JdbcTemplate jdbcTemplate,
            BarbershopAccessResolver accessResolver,
            PasswordEncoder passwordEncoder,
            ForgotPasswordService passwordRecovery,
            Clock businessClock
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.accessResolver = accessResolver;
        this.passwordEncoder = passwordEncoder;
        this.passwordRecovery = passwordRecovery;
        this.businessClock = businessClock;
    }

    public BarbershopStaffListResponse list(AccountPrincipal principal) {
        UUID shopId = accessResolver.resolveForOwnerRead(principal).barbershopId();
        return new BarbershopStaffListResponse(queryMembers(
                "ORDER BY m.created_at, u.id", OffsetDateTime.now(businessClock), shopId
        ));
    }

    @Transactional
    public CreateBarbershopStaffResponse createManager(AccountPrincipal principal, CreateBarbershopManagerRequest request) {
        UUID shopId = accessResolver.resolveForOwnerWrite(principal).barbershopId();
        String name = request.name() == null ? "" : request.name().trim();
        if (name.isBlank() || name.length() > 160) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Informe um nome de até 160 caracteres.");
        }
        return createStaff(principal.id(), shopId, AccountRole.BARBERSHOP_MANAGER, null, name, request.email());
    }

    @Transactional
    public CreateBarbershopStaffResponse createBarberAccount(
            AccountPrincipal principal,
            UUID barberId,
            EnableBarberAccountRequest request
    ) {
        UUID shopId = accessResolver.resolveForOwnerWrite(principal).barbershopId();
        String barberName = jdbcTemplate.query("""
                SELECT name
                FROM barbershop_barbers
                WHERE id = ? AND barbershop_id = ?
                FOR UPDATE
                """, (rs, rowNum) -> rs.getString("name"), barberId, shopId)
                .stream().findFirst()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "BARBER_NOT_FOUND", "Barbeiro não encontrado."
                ));

        Boolean hasAccount = jdbcTemplate.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM barbershop_memberships WHERE barber_id = ? AND barbershop_id = ?)
                """, Boolean.class, barberId, shopId);
        if (Boolean.TRUE.equals(hasAccount)) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "BARBER_ACCOUNT_ALREADY_EXISTS", "Este barbeiro já tem uma conta vinculada."
            );
        }

        return createStaff(principal.id(), shopId, AccountRole.BARBERSHOP_BARBER, barberId, barberName, request.email());
    }

    @Transactional
    public BarbershopStaffMemberResponse disable(AccountPrincipal principal, UUID userId) {
        UUID shopId = accessResolver.resolveForOwnerWrite(principal).barbershopId();
        findMember(shopId, userId, true);
        jdbcTemplate.update("""
                UPDATE users
                SET enabled = FALSE, session_version = session_version + 1
                WHERE id = ?
                """, userId);
        deleteUnusedLinks(userId);
        return findMember(shopId, userId, false);
    }

    @Transactional
    public BarbershopStaffMemberResponse enable(AccountPrincipal principal, UUID userId) {
        UUID shopId = accessResolver.resolveForOwnerWrite(principal).barbershopId();
        findMember(shopId, userId, true);
        jdbcTemplate.update("UPDATE users SET enabled = TRUE WHERE id = ?", userId);
        return findMember(shopId, userId, false);
    }

    @Transactional
    public ActionLinkResponse issueResetLink(AccountPrincipal principal, UUID userId) {
        UUID shopId = accessResolver.resolveForOwnerWrite(principal).barbershopId();
        BarbershopStaffMemberResponse member = findMember(shopId, userId, true);
        deleteUnusedLinks(userId);
        Boolean hasConsumedInvite = jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM account_action_tokens
                    WHERE user_id = ? AND purpose = 'INVITE' AND used_at IS NOT NULL
                )
                """, Boolean.class, userId);
        AccountActionPurpose purpose = !member.enabled() && !Boolean.TRUE.equals(hasConsumedInvite)
                ? AccountActionPurpose.INVITE
                : AccountActionPurpose.PASSWORD_RESET;

        return passwordRecovery.issueAndNotify(
                userId, principal.id(), shopId, member.name(), member.email(), purpose, STAFF_LINK_VALIDITY_HOURS
        );
    }

    private CreateBarbershopStaffResponse createStaff(
            UUID actorId, UUID shopId, AccountRole role, UUID barberId, String name, String rawEmail
    ) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase(Locale.ROOT);
        if (email.length() > 320 || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_EMAIL", "Informe um e-mail válido.");
        }

        UUID userId = UUID.randomUUID();
        OffsetDateTime now = OffsetDateTime.now(businessClock);
        String unusablePasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
        try {
            jdbcTemplate.update("""
                    INSERT INTO users (id, email, display_name, password_hash, role, enabled, session_version, created_at)
                    VALUES (?, ?, ?, ?, ?, FALSE, 1, ?)
                    """, userId, email, name, unusablePasswordHash, role.name(), now);
        } catch (DuplicateKeyException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "Já existe uma conta com este e-mail.");
        }

        jdbcTemplate.update("""
                INSERT INTO barbershop_memberships (id, barbershop_id, user_id, role, barber_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), shopId, userId, role.name(), barberId, now);

        ActionLinkResponse link = passwordRecovery.issueAndNotify(
                userId, actorId, shopId, name, email, AccountActionPurpose.INVITE, STAFF_LINK_VALIDITY_HOURS
        );
        return new CreateBarbershopStaffResponse(findMember(shopId, userId, false), link);
    }

    private BarbershopStaffMemberResponse findMember(UUID shopId, UUID userId, boolean forUpdate) {
        String filter = forUpdate ? "AND u.id = ? FOR UPDATE OF m, u" : "AND u.id = ?";
        return queryMembers(filter, OffsetDateTime.now(businessClock), shopId, userId)
                .stream().findFirst()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "STAFF_MEMBER_NOT_FOUND", "Membro da equipe não encontrado."
                ));
    }

    private List<BarbershopStaffMemberResponse> queryMembers(String clause, Object... params) {
        return jdbcTemplate.query(SELECT_MEMBERS + clause, (rs, rowNum) -> {
            boolean enabled = rs.getBoolean("enabled");
            PlatformMemberStatus status = PlatformMemberStatus.DISABLED;
            if (enabled) {
                status = PlatformMemberStatus.ACTIVE;
            } else if (rs.getBoolean("pending_invite")) {
                status = PlatformMemberStatus.PENDING_INVITE;
            }
            return new BarbershopStaffMemberResponse(
                    rs.getString("id"), rs.getString("display_name"), rs.getString("email"),
                    AccountRole.valueOf(rs.getString("role")), rs.getString("barber_id"), rs.getString("barber_name"),
                    enabled, status, rs.getObject("created_at", OffsetDateTime.class)
            );
        }, params);
    }

    private void deleteUnusedLinks(UUID userId) {
        jdbcTemplate.update("DELETE FROM account_action_tokens WHERE user_id = ? AND used_at IS NULL", userId);
    }
}
