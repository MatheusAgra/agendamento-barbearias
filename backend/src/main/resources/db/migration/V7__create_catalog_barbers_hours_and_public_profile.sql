ALTER TABLE barbershops
    ADD COLUMN description VARCHAR(500),
    ADD COLUMN address_line VARCHAR(200),
    ADD COLUMN neighborhood VARCHAR(100),
    ADD COLUMN instagram_handle VARCHAR(60),
    ADD COLUMN accent_color VARCHAR(24) NOT NULL DEFAULT 'cobalt',
    ADD CONSTRAINT barbershops_accent_color_allowed CHECK (
        accent_color IN ('cobalt', 'emerald', 'amber', 'copper', 'crimson', 'violet')
    );

CREATE TABLE barbershop_services (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    description VARCHAR(300),
    duration_minutes INTEGER NOT NULL CHECK (duration_minutes >= 5 AND duration_minutes <= 480),
    price_minor BIGINT NOT NULL CHECK (price_minor > 0),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT barbershop_services_shop_id_unique UNIQUE (barbershop_id, id)
);

CREATE INDEX barbershop_services_shop_list_idx
    ON barbershop_services (barbershop_id, active, display_order, name);

CREATE TABLE barbershop_barbers (
    id UUID PRIMARY KEY,
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    name VARCHAR(120) NOT NULL,
    role_title VARCHAR(80),
    bio VARCHAR(280),
    phone VARCHAR(32),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    all_services BOOLEAN NOT NULL DEFAULT TRUE,
    uses_barbershop_hours BOOLEAN NOT NULL DEFAULT TRUE,
    display_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT barbershop_barbers_shop_id_unique UNIQUE (barbershop_id, id)
);

CREATE INDEX barbershop_barbers_shop_list_idx
    ON barbershop_barbers (barbershop_id, active, display_order, name);

CREATE TABLE barber_services (
    barbershop_id UUID NOT NULL,
    barber_id UUID NOT NULL,
    service_id UUID NOT NULL,
    PRIMARY KEY (barber_id, service_id),
    CONSTRAINT barber_services_barber_fk
        FOREIGN KEY (barbershop_id, barber_id)
        REFERENCES barbershop_barbers (barbershop_id, id)
        ON DELETE CASCADE,
    CONSTRAINT barber_services_service_fk
        FOREIGN KEY (barbershop_id, service_id)
        REFERENCES barbershop_services (barbershop_id, id)
        ON DELETE CASCADE
);

CREATE INDEX barber_services_service_idx
    ON barber_services (barbershop_id, service_id);

CREATE TABLE barbershop_business_hours (
    barbershop_id UUID NOT NULL REFERENCES barbershops (id) ON DELETE CASCADE,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    is_open BOOLEAN NOT NULL DEFAULT FALSE,
    open_time TIME,
    close_time TIME,
    break_start_time TIME,
    break_end_time TIME,
    PRIMARY KEY (barbershop_id, day_of_week),
    CONSTRAINT barbershop_business_hours_closed_null CHECK (
        is_open OR (
            open_time IS NULL
            AND close_time IS NULL
            AND break_start_time IS NULL
            AND break_end_time IS NULL
        )
    ),
    CONSTRAINT barbershop_business_hours_open_valid CHECK (
        NOT is_open OR (
            open_time IS NOT NULL
            AND close_time IS NOT NULL
            AND open_time < close_time
        )
    ),
    CONSTRAINT barbershop_business_hours_break_valid CHECK (
        (break_start_time IS NULL AND break_end_time IS NULL)
        OR (
            is_open
            AND break_start_time IS NOT NULL
            AND break_end_time IS NOT NULL
            AND break_start_time > open_time
            AND break_start_time < break_end_time
            AND break_end_time < close_time
        )
    )
);

CREATE TABLE barber_business_hours (
    barbershop_id UUID NOT NULL,
    barber_id UUID NOT NULL,
    day_of_week SMALLINT NOT NULL CHECK (day_of_week BETWEEN 1 AND 7),
    is_open BOOLEAN NOT NULL DEFAULT FALSE,
    open_time TIME,
    close_time TIME,
    break_start_time TIME,
    break_end_time TIME,
    PRIMARY KEY (barber_id, day_of_week),
    CONSTRAINT barber_business_hours_barber_fk
        FOREIGN KEY (barbershop_id, barber_id)
        REFERENCES barbershop_barbers (barbershop_id, id)
        ON DELETE CASCADE,
    CONSTRAINT barber_business_hours_closed_null CHECK (
        is_open OR (
            open_time IS NULL
            AND close_time IS NULL
            AND break_start_time IS NULL
            AND break_end_time IS NULL
        )
    ),
    CONSTRAINT barber_business_hours_open_valid CHECK (
        NOT is_open OR (
            open_time IS NOT NULL
            AND close_time IS NOT NULL
            AND open_time < close_time
        )
    ),
    CONSTRAINT barber_business_hours_break_valid CHECK (
        (break_start_time IS NULL AND break_end_time IS NULL)
        OR (
            is_open
            AND break_start_time IS NOT NULL
            AND break_end_time IS NOT NULL
            AND break_start_time > open_time
            AND break_start_time < break_end_time
            AND break_end_time < close_time
        )
    )
);
