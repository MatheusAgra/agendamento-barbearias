CREATE EXTENSION IF NOT EXISTS btree_gist SCHEMA public;

ALTER TABLE users
    DROP CONSTRAINT users_role_allowed;

ALTER TABLE users
    ADD CONSTRAINT users_role_allowed CHECK (
        role IN (
            'PLATFORM_OWNER',
            'PLATFORM_MANAGER',
            'BARBERSHOP_OWNER',
            'BARBERSHOP_MANAGER',
            'BARBERSHOP_BARBER'
        )
    );

CREATE TABLE media_assets (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    purpose VARCHAR(32) NOT NULL CHECK (purpose IN ('BARBERSHOP_LOGO', 'BARBER_AVATAR')),
    content_type VARCHAR(64) NOT NULL CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp')),
    size_bytes INTEGER NOT NULL CHECK (size_bytes > 0 AND size_bytes <= 2097152),
    data BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT media_assets_shop_id_unique UNIQUE (barbershop_id, id)
);

CREATE INDEX media_assets_shop_purpose_idx
    ON media_assets (barbershop_id, purpose, created_at DESC);

ALTER TABLE barbershops
    ADD COLUMN logo_asset_id UUID,
    ADD COLUMN booking_slot_interval_minutes INTEGER NOT NULL DEFAULT 15
        CHECK (booking_slot_interval_minutes IN (15, 20, 30, 60)),
    ADD COLUMN min_booking_notice_minutes INTEGER NOT NULL DEFAULT 30
        CHECK (min_booking_notice_minutes BETWEEN 0 AND 1440),
    ADD COLUMN max_booking_advance_days INTEGER NOT NULL DEFAULT 30
        CHECK (max_booking_advance_days BETWEEN 1 AND 90),
    ADD COLUMN cancellation_deadline_hours INTEGER NOT NULL DEFAULT 2
        CHECK (cancellation_deadline_hours BETWEEN 0 AND 72),
    ADD COLUMN reminder_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN reminder_hours_before INTEGER NOT NULL DEFAULT 2
        CHECK (reminder_hours_before BETWEEN 1 AND 24),
    ADD CONSTRAINT barbershops_logo_asset_fk
        FOREIGN KEY (id, logo_asset_id)
        REFERENCES media_assets (barbershop_id, id)
        ON DELETE SET NULL (logo_asset_id);

ALTER TABLE barbershop_barbers
    ADD COLUMN avatar_asset_id UUID,
    ADD CONSTRAINT barbershop_barbers_avatar_asset_fk
        FOREIGN KEY (barbershop_id, avatar_asset_id)
        REFERENCES media_assets (barbershop_id, id)
        ON DELETE SET NULL (avatar_asset_id);

CREATE TABLE barbershop_memberships (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    user_id UUID NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL CHECK (role IN ('BARBERSHOP_MANAGER', 'BARBERSHOP_BARBER')),
    barber_id UUID UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT barbershop_memberships_barber_role_valid CHECK (
        (role = 'BARBERSHOP_MANAGER' AND barber_id IS NULL)
        OR (role = 'BARBERSHOP_BARBER' AND barber_id IS NOT NULL)
    ),
    CONSTRAINT barbershop_memberships_barber_fk
        FOREIGN KEY (barbershop_id, barber_id)
        REFERENCES barbershop_barbers (barbershop_id, id)
        ON DELETE CASCADE
);

CREATE INDEX barbershop_memberships_shop_idx
    ON barbershop_memberships (barbershop_id, role, created_at);

CREATE TABLE appointments (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    barber_id UUID NOT NULL,
    service_id UUID NOT NULL,
    booking_code VARCHAR(16) NOT NULL,
    management_token_hash CHAR(64) NOT NULL UNIQUE,
    status VARCHAR(24) NOT NULL CHECK (status IN ('confirmed', 'completed', 'cancelled', 'no_show')),
    source VARCHAR(24) NOT NULL CHECK (source IN ('public_online', 'manual_panel')),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    customer_name VARCHAR(140) NOT NULL,
    customer_phone VARCHAR(32) NOT NULL,
    customer_email VARCHAR(320) NOT NULL,
    notes VARCHAR(400),
    service_name_snapshot VARCHAR(120) NOT NULL,
    service_duration_minutes_snapshot INTEGER NOT NULL CHECK (service_duration_minutes_snapshot BETWEEN 5 AND 480),
    service_price_minor_snapshot BIGINT NOT NULL CHECK (service_price_minor_snapshot > 0),
    barber_name_snapshot VARCHAR(120) NOT NULL,
    cancelled_at TIMESTAMPTZ,
    cancelled_by VARCHAR(24) CHECK (cancelled_by IS NULL OR cancelled_by IN ('customer', 'barbershop_staff', 'system')),
    cancellation_reason VARCHAR(300),
    created_by_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT appointments_time_valid CHECK (ends_at > starts_at),
    CONSTRAINT appointments_customer_email_normalized CHECK (customer_email = LOWER(BTRIM(customer_email))),
    CONSTRAINT appointments_shop_code_unique UNIQUE (barbershop_id, booking_code),
    CONSTRAINT appointments_barber_fk
        FOREIGN KEY (barbershop_id, barber_id)
        REFERENCES barbershop_barbers (barbershop_id, id)
        ON DELETE RESTRICT,
    CONSTRAINT appointments_service_fk
        FOREIGN KEY (barbershop_id, service_id)
        REFERENCES barbershop_services (barbershop_id, id)
        ON DELETE RESTRICT,
    CONSTRAINT appointments_no_overlap_per_barber
        EXCLUDE USING gist (
            barber_id public.gist_uuid_ops WITH =,
            tstzrange(starts_at, ends_at, '[)') WITH &&
        )
        WHERE (status = 'confirmed')
);

CREATE INDEX appointments_shop_starts_idx
    ON appointments (barbershop_id, starts_at, id);

CREATE INDEX appointments_barber_confirmed_starts_idx
    ON appointments (barbershop_id, barber_id, starts_at)
    WHERE status = 'confirmed';

CREATE INDEX appointments_shop_status_starts_idx
    ON appointments (barbershop_id, status, starts_at);

CREATE TABLE barber_time_blocks (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    barber_id UUID,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(200) NOT NULL,
    created_by_user_id UUID REFERENCES users (id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT barber_time_blocks_time_valid CHECK (ends_at > starts_at),
    CONSTRAINT barber_time_blocks_barber_fk
        FOREIGN KEY (barbershop_id, barber_id)
        REFERENCES barbershop_barbers (barbershop_id, id)
        ON DELETE CASCADE
);

CREATE INDEX barber_time_blocks_shop_starts_idx
    ON barber_time_blocks (barbershop_id, starts_at, ends_at);

CREATE TABLE notification_deliveries (
    id UUID PRIMARY KEY,
    barbershop_id UUID REFERENCES barbershops (id) ON DELETE CASCADE,
    appointment_id UUID REFERENCES appointments (id) ON DELETE CASCADE,
    channel VARCHAR(24) NOT NULL CHECK (channel IN ('EMAIL', 'WHATSAPP')),
    event_type VARCHAR(40) NOT NULL CHECK (
        event_type IN (
            'BOOKING_CONFIRMED',
            'BOOKING_CANCELLED',
            'BOOKING_REMINDER',
            'PASSWORD_RESET',
            'STAFF_INVITE'
        )
    ),
    recipient_name VARCHAR(160),
    recipient_address VARCHAR(320) NOT NULL,
    subject VARCHAR(200),
    body TEXT NOT NULL,
    status VARCHAR(24) NOT NULL CHECK (status IN ('SENT', 'LOGGED', 'FAILED')),
    error_message VARCHAR(400),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX notification_deliveries_shop_created_idx
    ON notification_deliveries (barbershop_id, created_at DESC);

CREATE UNIQUE INDEX notification_deliveries_reminder_unique
    ON notification_deliveries (appointment_id, event_type, channel)
    WHERE appointment_id IS NOT NULL AND event_type = 'BOOKING_REMINDER';
