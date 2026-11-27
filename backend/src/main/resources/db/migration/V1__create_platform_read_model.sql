CREATE TABLE users (
    id UUID PRIMARY KEY,
    email VARCHAR(320) NOT NULL,
    display_name VARCHAR(160) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(32) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT users_email_normalized CHECK (email = LOWER(BTRIM(email))),
    CONSTRAINT users_role_allowed CHECK (role IN ('PLATFORM_OWNER', 'PLATFORM_MANAGER', 'BARBERSHOP_OWNER'))
);

CREATE UNIQUE INDEX users_email_lower_unique ON users (LOWER(email));

CREATE TABLE barbershops (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    city VARCHAR(100),
    state CHAR(2),
    status VARCHAR(24) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT barbershops_status_allowed CHECK (status IN ('active', 'suspended', 'closed')),
    CONSTRAINT barbershops_state_format CHECK (state IS NULL OR state ~ '^[A-Z]{2}$')
);

CREATE INDEX barbershops_name_lower_idx ON barbershops (LOWER(name));
CREATE INDEX barbershops_status_name_idx ON barbershops (status, name, id);

CREATE TABLE subscriptions (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id),
    plan_name VARCHAR(120),
    status VARCHAR(24) NOT NULL,
    amount_minor BIGINT NOT NULL,
    next_due_date DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT subscriptions_status_allowed CHECK (status IN ('active', 'pending', 'cancelled')),
    CONSTRAINT subscriptions_amount_non_negative CHECK (amount_minor >= 0),
    CONSTRAINT subscriptions_id_barbershop_unique UNIQUE (id, barbershop_id)
);

CREATE INDEX subscriptions_barbershop_latest_idx
    ON subscriptions (barbershop_id, created_at DESC, id DESC);
CREATE INDEX subscriptions_status_idx ON subscriptions (status, next_due_date, id);
CREATE INDEX subscriptions_plan_name_lower_idx ON subscriptions (LOWER(plan_name));

CREATE TABLE invoices (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id),
    subscription_id UUID NOT NULL,
    amount_minor BIGINT NOT NULL,
    balance_minor BIGINT NOT NULL,
    due_date DATE NOT NULL,
    status VARCHAR(24) NOT NULL,
    paid_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT invoices_status_allowed CHECK (status IN ('open', 'paid', 'cancelled')),
    CONSTRAINT invoices_amount_non_negative CHECK (amount_minor >= 0),
    CONSTRAINT invoices_balance_valid CHECK (balance_minor >= 0 AND balance_minor <= amount_minor),
    CONSTRAINT invoices_paid_balance_zero CHECK (status <> 'paid' OR balance_minor = 0),
    CONSTRAINT invoices_open_balance_positive CHECK (status <> 'open' OR balance_minor > 0),
    CONSTRAINT invoices_subscription_barbershop_fk
        FOREIGN KEY (subscription_id, barbershop_id)
        REFERENCES subscriptions (id, barbershop_id)
);

CREATE INDEX invoices_barbershop_due_idx ON invoices (barbershop_id, due_date, id);
CREATE INDEX invoices_subscription_idx ON invoices (subscription_id, created_at DESC, id DESC);
CREATE INDEX invoices_open_due_idx ON invoices (due_date, id) WHERE status = 'open' AND balance_minor > 0;

CREATE TABLE monthly_platform_snapshots (
    period_month DATE PRIMARY KEY,
    monthly_recurring_revenue_minor BIGINT NOT NULL,
    active_barbershops BIGINT NOT NULL,
    captured_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT monthly_platform_snapshots_month_start CHECK (
        EXTRACT(DAY FROM period_month) = 1
    ),
    CONSTRAINT monthly_platform_snapshots_revenue_non_negative CHECK (
        monthly_recurring_revenue_minor >= 0
    ),
    CONSTRAINT monthly_platform_snapshots_barbershops_non_negative CHECK (
        active_barbershops >= 0
    )
);
