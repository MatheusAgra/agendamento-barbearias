CREATE TABLE platform_settings (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    plan_name VARCHAR(120) NOT NULL CHECK (char_length(btrim(plan_name)) > 0),
    plan_amount_minor BIGINT NOT NULL CHECK (plan_amount_minor > 0),
    grace_period_days INTEGER NOT NULL CHECK (grace_period_days BETWEEN 0 AND 30),
    updated_at TIMESTAMPTZ NOT NULL,
    updated_by_user_id UUID REFERENCES users (id)
);
