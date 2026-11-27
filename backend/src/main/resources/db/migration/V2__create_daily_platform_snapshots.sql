CREATE TABLE daily_platform_snapshots (
    business_date DATE PRIMARY KEY,
    monthly_recurring_revenue_minor BIGINT NOT NULL,
    captured_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT daily_platform_snapshots_revenue_non_negative CHECK (
        monthly_recurring_revenue_minor >= 0
    )
);
