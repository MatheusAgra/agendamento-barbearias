package com.barberplatform.barbershops;

import com.barberplatform.billing.BillingService;
import com.barberplatform.billing.api.BillingStatusResponse;
import com.barberplatform.identity.AccountPrincipal;
import com.barberplatform.identity.AccountRole;
import com.barberplatform.shared.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Resolve o estabelecimento autorizado a partir da identidade verificada no servidor,
 * impedindo acesso cruzado entre barbearias e impondo restrições por papel e assinatura.
 */
@Service
public class BarbershopAccessResolver {

    private final NamedParameterJdbcTemplate jdbcTemplate;
    private final BillingService billingService;

    public BarbershopAccessResolver(
            NamedParameterJdbcTemplate jdbcTemplate,
            BillingService billingService
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.billingService = billingService;
    }

    public BarbershopAccess resolveForRead(AccountPrincipal principal) {
        return findAccess(principal, false)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia vinculada a esta conta."
                ));
    }

    public BarbershopAccess resolveForManagementRead(AccountPrincipal principal) {
        if (principal == null || !principal.role().canManageBarbershop()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Sua conta não tem permissão para consultar esta seção da barbearia."
            );
        }
        return resolveForRead(principal);
    }

    public BarbershopAccess resolveForManagementWrite(AccountPrincipal principal) {
        if (principal == null || !principal.role().canManageBarbershop()) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Apenas o dono ou gerente da barbearia pode realizar esta alteração."
            );
        }
        return resolveForOperationalWrite(principal, false);
    }

    public BarbershopAccess resolveForOwnerWrite(AccountPrincipal principal) {
        if (principal == null || principal.role() != AccountRole.BARBERSHOP_OWNER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Apenas o dono da barbearia pode gerenciar contas e permissões."
            );
        }
        return resolveForOperationalWrite(principal, false);
    }

    public BarbershopAccess resolveForOwnerRead(AccountPrincipal principal) {
        if (principal == null || principal.role() != AccountRole.BARBERSHOP_OWNER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Apenas o dono da barbearia pode consultar contas e permissões."
            );
        }
        return resolveForRead(principal);
    }

    public BarbershopAccess resolveForOperationalWrite(AccountPrincipal principal, boolean allowBarber) {
        if (principal == null || !principal.role().isBarbershopStaff()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Acesso negado.");
        }
        if (!allowBarber && principal.role() == AccountRole.BARBERSHOP_BARBER) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "FORBIDDEN",
                    "Sua conta de barbeiro não tem permissão para esta alteração."
            );
        }

        BarbershopAccess access = findAccess(principal, true)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BARBERSHOP_NOT_FOUND",
                        "Nenhuma barbearia vinculada a esta conta."
                ));

        assertOperationallyWritable(access);
        return access;
    }

    public void assertOperationallyWritable(BarbershopAccess access) {
        if ("suspended".equals(access.barbershopStatus())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "BARBERSHOP_SUSPENDED",
                    "Sua barbearia está suspensa pela plataforma. Entre em contato com o suporte para reativação."
            );
        }
        if (!"active".equals(access.barbershopStatus())) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "BARBERSHOP_INACTIVE",
                    "Sua barbearia não está ativa para alterações."
            );
        }
        if (access.ownerUserId() != null) {
            BillingStatusResponse billingStatus = billingService.status(access.ownerUserId());
            if (!billingStatus.accessState().isOperationallyAllowed()) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SUBSCRIPTION_BLOCKED",
                        "Sua assinatura está bloqueada ou expirada. Regularize a cobrança para editar a barbearia."
                );
            }
        }
    }

    public boolean isOperationallyAvailableForPublic(UUID barbershopId, UUID ownerUserId, String status) {
        if (!"active".equals(status)) {
            return false;
        }
        if (ownerUserId != null) {
            return billingService.status(ownerUserId).accessState().isOperationallyAllowed();
        }
        Boolean activeSub = jdbcTemplate.queryForObject("""
                        SELECT EXISTS (
                            SELECT 1
                            FROM subscriptions
                            WHERE barbershop_id = :barbershopId
                              AND status = 'active'
                        )
                        """,
                new MapSqlParameterSource("barbershopId", barbershopId),
                Boolean.class);
        return Boolean.TRUE.equals(activeSub);
    }

    public BillingStatusResponse getBillingStatusForStaff(AccountPrincipal principal) {
        if (principal == null || !principal.role().isBarbershopStaff()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Acesso negado.");
        }
        if (principal.role() == AccountRole.BARBERSHOP_OWNER) {
            return billingService.status(principal.id());
        }
        BarbershopAccess access = resolveForRead(principal);
        if (access.ownerUserId() == null) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "BARBERSHOP_NOT_FOUND",
                    "Assinatura da barbearia não encontrada."
            );
        }
        return billingService.status(access.ownerUserId());
    }

    public Optional<UUID> findBarberIdForUser(UUID userId) {
        List<UUID> rows = jdbcTemplate.query("""
                        SELECT barber_id
                        FROM barbershop_memberships
                        WHERE user_id = :userId
                          AND barber_id IS NOT NULL
                        """,
                new MapSqlParameterSource("userId", userId),
                (rs, rowNum) -> rs.getObject("barber_id", UUID.class));
        return rows.stream().findFirst();
    }

    private Optional<BarbershopAccess> findAccess(AccountPrincipal principal, boolean forUpdate) {
        if (principal == null || !principal.role().isBarbershopStaff()) {
            return Optional.empty();
        }
        if (principal.role() == AccountRole.BARBERSHOP_OWNER) {
            String sql = """
                    SELECT id, owner_user_id, name, slug, status
                    FROM barbershops
                    WHERE owner_user_id = :userId
                    """ + (forUpdate ? " FOR UPDATE" : "");
            List<BarbershopAccess> rows = jdbcTemplate.query(
                    sql,
                    new MapSqlParameterSource("userId", principal.id()),
                    (rs, rowNum) -> new BarbershopAccess(
                            rs.getObject("id", UUID.class),
                            rs.getObject("owner_user_id", UUID.class),
                            rs.getString("name"),
                            rs.getString("slug"),
                            rs.getString("status"),
                            AccountRole.BARBERSHOP_OWNER,
                            null
                    )
            );
            return rows.stream().findFirst();
        }

        String sql = """
                SELECT b.id, b.owner_user_id, b.name, b.slug, b.status, m.role, m.barber_id
                FROM barbershop_memberships m
                JOIN barbershops b ON b.id = m.barbershop_id
                WHERE m.user_id = :userId
                """ + (forUpdate ? " FOR UPDATE OF b" : "");
        List<BarbershopAccess> rows = jdbcTemplate.query(
                sql,
                new MapSqlParameterSource("userId", principal.id()),
                (rs, rowNum) -> new BarbershopAccess(
                        rs.getObject("id", UUID.class),
                        rs.getObject("owner_user_id", UUID.class),
                        rs.getString("name"),
                        rs.getString("slug"),
                        rs.getString("status"),
                        AccountRole.valueOf(rs.getString("role")),
                        rs.getObject("barber_id", UUID.class)
                )
        );
        return rows.stream().findFirst();
    }
}
