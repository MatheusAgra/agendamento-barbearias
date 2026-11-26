ALTER TABLE users
    ADD COLUMN session_version BIGINT NOT NULL DEFAULT 1;

CREATE TABLE account_action_tokens (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash CHAR(64) NOT NULL UNIQUE,
    purpose VARCHAR(32) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_by_user_id UUID REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT account_action_tokens_purpose_allowed CHECK (purpose IN ('INVITE', 'PASSWORD_RESET'))
);

CREATE INDEX account_action_tokens_user_pending_idx
    ON account_action_tokens (user_id, used_at, expires_at);

DO $$
BEGIN
    IF to_regclass('platform_audit_logs') IS NOT NULL THEN
        ALTER TABLE platform_audit_logs
            DROP CONSTRAINT IF EXISTS platform_audit_logs_action_type_allowed;
        ALTER TABLE platform_audit_logs
            ADD CONSTRAINT platform_audit_logs_action_type_allowed CHECK (
                action_type IN (
                    'BARBERSHOP_SUSPENDED',
                    'BARBERSHOP_REACTIVATED',
                    'SUBSCRIPTION_CANCELLED',
                    'TEAM_MANAGER_CREATED',
                    'TEAM_MEMBER_DISABLED',
                    'TEAM_MEMBER_ENABLED',
                    'TEAM_RESET_LINK_ISSUED'
                )
            );

        ALTER TABLE platform_audit_logs
            DROP CONSTRAINT IF EXISTS platform_audit_logs_target_type_allowed;
        ALTER TABLE platform_audit_logs
            ADD CONSTRAINT platform_audit_logs_target_type_allowed CHECK (
                target_type IN ('barbershop', 'subscription', 'platform_user')
            );
    END IF;
END $$;
