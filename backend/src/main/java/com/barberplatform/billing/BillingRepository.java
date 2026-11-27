package com.barberplatform.billing;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class BillingRepository {

    private static final RowMapper<SubscriptionRecord> SUBSCRIPTION_MAPPER = (rs, rowNum) -> new SubscriptionRecord(
            rs.getObject("id", UUID.class),
            rs.getObject("barbershop_id", UUID.class),
            rs.getObject("owner_user_id", UUID.class),
            rs.getString("plan_name"),
            rs.getString("status"),
            rs.getLong("amount_minor"),
            rs.getObject("next_due_date", LocalDate.class),
            rs.getObject("current_period_end", LocalDate.class),
            rs.getBoolean("cancel_at_period_end"),
            rs.getString("asaas_subscription_id"),
            rs.getString("checkout_url")
    );

    private static final RowMapper<InvoiceRecord> INVOICE_MAPPER = (rs, rowNum) -> new InvoiceRecord(
            rs.getObject("id", UUID.class),
            rs.getObject("barbershop_id", UUID.class),
            rs.getObject("owner_user_id", UUID.class),
            rs.getObject("subscription_id", UUID.class),
            rs.getLong("amount_minor"),
            rs.getLong("balance_minor"),
            rs.getObject("due_date", LocalDate.class),
            rs.getString("status"),
            rs.getObject("paid_at", OffsetDateTime.class),
            rs.getString("asaas_payment_id"),
            rs.getString("invoice_url")
    );

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public BillingRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<OwnerBillingAccount> lockOwnerAccount(UUID ownerUserId) {
        List<OwnerBillingAccount> rows = jdbcTemplate.query("""
                        SELECT id, display_name, email, document_number, asaas_customer_id
                        FROM users
                        WHERE id = :ownerUserId
                        FOR UPDATE
                        """,
                new MapSqlParameterSource("ownerUserId", ownerUserId),
                (rs, rowNum) -> new OwnerBillingAccount(
                        rs.getObject("id", UUID.class),
                        rs.getString("display_name"),
                        rs.getString("email"),
                        rs.getString("document_number"),
                        rs.getString("asaas_customer_id")
                ));
        return rows.stream().findFirst();
    }

    public void updateAsaasCustomerId(UUID ownerUserId, String asaasCustomerId) {
        jdbcTemplate.update("""
                        UPDATE users
                        SET asaas_customer_id = :asaasCustomerId
                        WHERE id = :ownerUserId
                        """,
                new MapSqlParameterSource()
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("asaasCustomerId", asaasCustomerId));
    }

    public Optional<UUID> findBarbershopIdByOwner(UUID ownerUserId) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                            SELECT id
                            FROM barbershops
                            WHERE owner_user_id = :ownerUserId
                            """,
                    new MapSqlParameterSource("ownerUserId", ownerUserId),
                    UUID.class));
        } catch (EmptyResultDataAccessException exception) {
            return Optional.empty();
        }
    }

    public List<SubscriptionRecord> findSubscriptionsByOwner(UUID ownerUserId) {
        return jdbcTemplate.query("""
                        SELECT id, barbershop_id, owner_user_id, plan_name, status, amount_minor,
                               next_due_date, current_period_end, cancel_at_period_end,
                               asaas_subscription_id, checkout_url
                        FROM subscriptions
                        WHERE owner_user_id = :ownerUserId
                        ORDER BY created_at DESC, id DESC
                        """,
                new MapSqlParameterSource("ownerUserId", ownerUserId),
                SUBSCRIPTION_MAPPER);
    }

    public List<InvoiceRecord> findInvoicesByOwner(UUID ownerUserId) {
        return jdbcTemplate.query("""
                        SELECT id, barbershop_id, owner_user_id, subscription_id, amount_minor,
                               balance_minor, due_date, status, paid_at, asaas_payment_id, invoice_url
                        FROM invoices
                        WHERE owner_user_id = :ownerUserId
                        ORDER BY due_date ASC, created_at ASC, id ASC
                        """,
                new MapSqlParameterSource("ownerUserId", ownerUserId),
                INVOICE_MAPPER);
    }

    public void insertSubscription(
            UUID id,
            UUID barbershopId,
            UUID ownerUserId,
            String planName,
            String status,
            long amountMinor,
            LocalDate nextDueDate,
            String asaasSubscriptionId,
            String checkoutUrl
    ) {
        jdbcTemplate.update("""
                        INSERT INTO subscriptions (
                            id, barbershop_id, owner_user_id, plan_name, status, amount_minor,
                            next_due_date, current_period_end, cancel_at_period_end,
                            asaas_subscription_id, checkout_url
                        ) VALUES (
                            :id, :barbershopId, :ownerUserId, :planName, :status, :amountMinor,
                            :nextDueDate, NULL, FALSE, :asaasSubscriptionId, :checkoutUrl
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("planName", planName)
                        .addValue("status", status)
                        .addValue("amountMinor", amountMinor)
                        .addValue("nextDueDate", nextDueDate)
                        .addValue("asaasSubscriptionId", asaasSubscriptionId)
                        .addValue("checkoutUrl", checkoutUrl));
    }

    public void insertOpenInvoice(
            UUID id,
            UUID barbershopId,
            UUID ownerUserId,
            UUID subscriptionId,
            long amountMinor,
            LocalDate dueDate,
            String asaasPaymentId,
            String invoiceUrl
    ) {
        jdbcTemplate.update("""
                        INSERT INTO invoices (
                            id, barbershop_id, owner_user_id, subscription_id, amount_minor,
                            balance_minor, due_date, status, paid_at, asaas_payment_id, invoice_url
                        ) VALUES (
                            :id, :barbershopId, :ownerUserId, :subscriptionId, :amountMinor,
                            :amountMinor, :dueDate, 'open', NULL, :asaasPaymentId, :invoiceUrl
                        )
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("barbershopId", barbershopId)
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("subscriptionId", subscriptionId)
                        .addValue("amountMinor", amountMinor)
                        .addValue("dueDate", dueDate)
                        .addValue("asaasPaymentId", asaasPaymentId)
                        .addValue("invoiceUrl", invoiceUrl));
    }

    public void markSubscriptionCancelledAtPeriodEnd(UUID subscriptionId, LocalDate today) {
        jdbcTemplate.update("""
                        UPDATE subscriptions
                        SET status = 'cancelled',
                            cancel_at_period_end = TRUE
                        WHERE id = :subscriptionId
                        """,
                new MapSqlParameterSource("subscriptionId", subscriptionId));

        jdbcTemplate.update("""
                        UPDATE invoices
                        SET status = 'cancelled',
                            balance_minor = 0
                        WHERE subscription_id = :subscriptionId
                          AND status = 'open'
                          AND due_date >= :today
                        """,
                new MapSqlParameterSource()
                        .addValue("subscriptionId", subscriptionId)
                        .addValue("today", today));
    }

    public boolean recordWebhookEventIfNew(String providerEventId, String eventType, String payloadJson) {
        int rows = jdbcTemplate.update("""
                        INSERT INTO billing_webhook_events (provider_event_id, event_type, payload)
                        VALUES (:providerEventId, :eventType, CAST(:payloadJson AS jsonb))
                        ON CONFLICT (provider_event_id) DO NOTHING
                        """,
                new MapSqlParameterSource()
                        .addValue("providerEventId", providerEventId)
                        .addValue("eventType", eventType)
                        .addValue("payloadJson", payloadJson));
        return rows == 1;
    }

    public Optional<SubscriptionRecord> findSubscriptionByIdForUpdate(UUID subscriptionId) {
        List<SubscriptionRecord> rows = jdbcTemplate.query("""
                        SELECT id, barbershop_id, owner_user_id, plan_name, status, amount_minor,
                               next_due_date, current_period_end, cancel_at_period_end,
                               asaas_subscription_id, checkout_url
                        FROM subscriptions
                        WHERE id = :subscriptionId
                        FOR UPDATE
                        """,
                new MapSqlParameterSource("subscriptionId", subscriptionId),
                SUBSCRIPTION_MAPPER);
        return rows.stream().findFirst();
    }

    public Optional<SubscriptionRecord> findSubscriptionByAsaasIdForUpdate(String asaasSubscriptionId) {
        List<SubscriptionRecord> rows = jdbcTemplate.query("""
                        SELECT id, barbershop_id, owner_user_id, plan_name, status, amount_minor,
                               next_due_date, current_period_end, cancel_at_period_end,
                               asaas_subscription_id, checkout_url
                        FROM subscriptions
                        WHERE asaas_subscription_id = :asaasSubscriptionId
                        FOR UPDATE
                        """,
                new MapSqlParameterSource("asaasSubscriptionId", asaasSubscriptionId),
                SUBSCRIPTION_MAPPER);
        return rows.stream().findFirst();
    }

    public void upsertOpenInvoiceFromWebhook(
            UUID invoiceId,
            UUID barbershopId,
            UUID ownerUserId,
            UUID subscriptionId,
            long amountMinor,
            LocalDate dueDate,
            String asaasPaymentId,
            String invoiceUrl
    ) {
        jdbcTemplate.update("""
                        INSERT INTO invoices (
                            id, barbershop_id, owner_user_id, subscription_id, amount_minor,
                            balance_minor, due_date, status, paid_at, asaas_payment_id, invoice_url
                        ) VALUES (
                            :id, :barbershopId, :ownerUserId, :subscriptionId, :amountMinor,
                            :amountMinor, :dueDate, 'open', NULL, :asaasPaymentId, :invoiceUrl
                        )
                        ON CONFLICT (asaas_payment_id) DO UPDATE SET
                            invoice_url = COALESCE(EXCLUDED.invoice_url, invoices.invoice_url),
                            due_date = CASE
                                WHEN invoices.status = 'open' THEN EXCLUDED.due_date
                                ELSE invoices.due_date
                            END
                        """,
                new MapSqlParameterSource()
                        .addValue("id", invoiceId)
                        .addValue("barbershopId", barbershopId)
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("subscriptionId", subscriptionId)
                        .addValue("amountMinor", amountMinor)
                        .addValue("dueDate", dueDate)
                        .addValue("asaasPaymentId", asaasPaymentId)
                        .addValue("invoiceUrl", invoiceUrl));
    }

    public void upsertPaidInvoiceFromWebhook(
            UUID invoiceId,
            UUID barbershopId,
            UUID ownerUserId,
            UUID subscriptionId,
            long amountMinor,
            LocalDate dueDate,
            OffsetDateTime paidAt,
            String asaasPaymentId,
            String invoiceUrl
    ) {
        jdbcTemplate.update("""
                        INSERT INTO invoices (
                            id, barbershop_id, owner_user_id, subscription_id, amount_minor,
                            balance_minor, due_date, status, paid_at, asaas_payment_id, invoice_url
                        ) VALUES (
                            :id, :barbershopId, :ownerUserId, :subscriptionId, :amountMinor,
                            0, :dueDate, 'paid', :paidAt, :asaasPaymentId, :invoiceUrl
                        )
                        ON CONFLICT (asaas_payment_id) DO UPDATE SET
                            status = 'paid',
                            balance_minor = 0,
                            paid_at = COALESCE(invoices.paid_at, EXCLUDED.paid_at),
                            invoice_url = COALESCE(EXCLUDED.invoice_url, invoices.invoice_url)
                        """,
                new MapSqlParameterSource()
                        .addValue("id", invoiceId)
                        .addValue("barbershopId", barbershopId)
                        .addValue("ownerUserId", ownerUserId)
                        .addValue("subscriptionId", subscriptionId)
                        .addValue("amountMinor", amountMinor)
                        .addValue("dueDate", dueDate)
                        .addValue("paidAt", paidAt)
                        .addValue("asaasPaymentId", asaasPaymentId)
                        .addValue("invoiceUrl", invoiceUrl));
    }

    public void activateOrExtendSubscription(
            UUID subscriptionId,
            boolean allowActivate,
            LocalDate nextDueDate,
            LocalDate currentPeriodEnd
    ) {
        jdbcTemplate.update("""
                        UPDATE subscriptions
                        SET status = CASE
                                WHEN cancel_at_period_end THEN status
                                WHEN :allowActivate THEN 'active'
                                ELSE status
                            END,
                            next_due_date = CASE
                                WHEN next_due_date IS NULL THEN :nextDueDate
                                ELSE GREATEST(next_due_date, :nextDueDate)
                            END,
                            current_period_end = CASE
                                WHEN current_period_end IS NULL THEN :currentPeriodEnd
                                ELSE GREATEST(current_period_end, :currentPeriodEnd)
                            END
                        WHERE id = :subscriptionId
                        """,
                new MapSqlParameterSource()
                        .addValue("subscriptionId", subscriptionId)
                        .addValue("allowActivate", allowActivate)
                        .addValue("nextDueDate", nextDueDate)
                        .addValue("currentPeriodEnd", currentPeriodEnd));
    }

    public void markInvoiceDeleted(String asaasPaymentId) {
        jdbcTemplate.update("""
                        UPDATE invoices
                        SET status = 'cancelled',
                            balance_minor = 0
                        WHERE asaas_payment_id = :asaasPaymentId
                          AND status <> 'paid'
                        """,
                new MapSqlParameterSource("asaasPaymentId", asaasPaymentId));
    }

    public void markSubscriptionDeletedFromWebhook(String asaasSubscriptionId) {
        jdbcTemplate.update("""
                        UPDATE subscriptions
                        SET status = 'cancelled',
                            cancel_at_period_end = TRUE
                        WHERE asaas_subscription_id = :asaasSubscriptionId
                        """,
                new MapSqlParameterSource("asaasSubscriptionId", asaasSubscriptionId));
    }

    public record OwnerBillingAccount(
            UUID id,
            String displayName,
            String email,
            String documentNumber,
            String asaasCustomerId
    ) {
    }

    public record SubscriptionRecord(
            UUID id,
            UUID barbershopId,
            UUID ownerUserId,
            String planName,
            String status,
            long amountMinor,
            LocalDate nextDueDate,
            LocalDate currentPeriodEnd,
            boolean cancelAtPeriodEnd,
            String asaasSubscriptionId,
            String checkoutUrl
    ) {
    }

    public record InvoiceRecord(
            UUID id,
            UUID barbershopId,
            UUID ownerUserId,
            UUID subscriptionId,
            long amountMinor,
            long balanceMinor,
            LocalDate dueDate,
            String status,
            OffsetDateTime paidAt,
            String asaasPaymentId,
            String invoiceUrl
    ) {
    }
}
