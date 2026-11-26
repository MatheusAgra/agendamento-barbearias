CREATE TABLE platform_audit_logs (
    id UUID PRIMARY KEY,
    actor_user_id UUID NOT NULL REFERENCES users (id),
    actor_name VARCHAR(160) NOT NULL,
    actor_email VARCHAR(320) NOT NULL,
    actor_role VARCHAR(32) NOT NULL,
    action_type VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id UUID NOT NULL,
    barbershop_id UUID REFERENCES barbershops (id),
    reason TEXT NOT NULL,
    previous_state VARCHAR(64) NOT NULL,
    new_state VARCHAR(64) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT platform_audit_logs_action_type_allowed CHECK (
        action_type IN ('BARBERSHOP_SUSPENDED', 'BARBERSHOP_REACTIVATED', 'SUBSCRIPTION_CANCELLED')
    ),
    CONSTRAINT platform_audit_logs_target_type_allowed CHECK (
        target_type IN ('barbershop', 'subscription')
    ),
    CONSTRAINT platform_audit_logs_reason_length CHECK (
        CHAR_LENGTH(BTRIM(reason)) BETWEEN 5 AND 500
    )
);

CREATE INDEX platform_audit_logs_created_at_idx
    ON platform_audit_logs (created_at DESC, id DESC);

CREATE INDEX platform_audit_logs_barbershop_idx
    ON platform_audit_logs (barbershop_id, created_at DESC, id DESC)
    WHERE barbershop_id IS NOT NULL;

CREATE INDEX platform_audit_logs_action_type_idx
    ON platform_audit_logs (action_type, created_at DESC, id DESC);
