ALTER TABLE users
    ADD COLUMN document_number VARCHAR(14),
    ADD COLUMN asaas_customer_id VARCHAR(80),
    ADD CONSTRAINT users_document_number_format CHECK (
        document_number IS NULL OR document_number ~ '^([0-9]{11}|[0-9]{14})$'
    ),
    ADD CONSTRAINT users_asaas_customer_id_unique UNIQUE (asaas_customer_id);

ALTER TABLE barbershops
    ADD COLUMN owner_user_id UUID REFERENCES users (id),
    ADD COLUMN phone VARCHAR(32),
    ADD COLUMN slug VARCHAR(100),
    ADD CONSTRAINT barbershops_owner_user_unique UNIQUE (owner_user_id),
    ADD CONSTRAINT barbershops_slug_format CHECK (
        slug IS NULL OR slug ~ '^[a-z0-9]+(?:-[a-z0-9]+)*$'
    );

CREATE UNIQUE INDEX barbershops_slug_lower_unique
    ON barbershops (LOWER(slug))
    WHERE slug IS NOT NULL;

ALTER TABLE subscriptions
    ALTER COLUMN barbershop_id DROP NOT NULL,
    ADD COLUMN owner_user_id UUID REFERENCES users (id),
    ADD COLUMN asaas_subscription_id VARCHAR(80),
    ADD COLUMN checkout_url TEXT,
    ADD COLUMN current_period_end DATE,
    ADD COLUMN cancel_at_period_end BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT subscriptions_asaas_subscription_id_unique UNIQUE (asaas_subscription_id);

CREATE INDEX subscriptions_owner_latest_idx
    ON subscriptions (owner_user_id, created_at DESC, id DESC)
    WHERE owner_user_id IS NOT NULL;

CREATE UNIQUE INDEX subscriptions_one_open_per_owner_unique
    ON subscriptions (owner_user_id)
    WHERE owner_user_id IS NOT NULL AND status IN ('pending', 'active');

ALTER TABLE invoices
    ALTER COLUMN barbershop_id DROP NOT NULL,
    ADD COLUMN owner_user_id UUID REFERENCES users (id),
    ADD COLUMN asaas_payment_id VARCHAR(80),
    ADD COLUMN invoice_url TEXT,
    ADD CONSTRAINT invoices_asaas_payment_id_unique UNIQUE (asaas_payment_id),
    ADD CONSTRAINT invoices_subscription_fk FOREIGN KEY (subscription_id) REFERENCES subscriptions (id);

CREATE INDEX invoices_owner_due_idx
    ON invoices (owner_user_id, due_date DESC, id DESC)
    WHERE owner_user_id IS NOT NULL;

CREATE TABLE billing_webhook_events (
    provider_event_id VARCHAR(120) PRIMARY KEY,
    event_type VARCHAR(80) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    payload JSONB NOT NULL
);
