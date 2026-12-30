ALTER TABLE businesses
    ADD COLUMN time_zone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata',
    ADD COLUMN currency CHAR(3) NOT NULL DEFAULT 'INR';

CREATE TABLE services (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id         UUID         NOT NULL REFERENCES businesses(id),
    name                VARCHAR(120) NOT NULL,
    description         VARCHAR(2000),
    duration_minutes    INTEGER      NOT NULL CHECK (duration_minutes BETWEEN 5 AND 480),
    buffer_minutes      INTEGER      NOT NULL DEFAULT 0 CHECK (buffer_minutes BETWEEN 0 AND 120),
    price_minor         BIGINT       NOT NULL DEFAULT 0 CHECK (price_minor >= 0),
    delivery_mode       VARCHAR(20)  NOT NULL
                        CHECK (delivery_mode IN ('AT_BUSINESS', 'AT_CUSTOMER', 'ONLINE')),
    confirmation_mode   VARCHAR(20)  NOT NULL DEFAULT 'MANUAL'
                        CHECK (confirmation_mode IN ('MANUAL', 'AUTOMATIC')),
    active              BOOLEAN      NOT NULL DEFAULT true,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (business_id, id)
);
CREATE INDEX services_business_active ON services (business_id, active);

CREATE TABLE resources (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID         NOT NULL REFERENCES businesses(id),
    name        VARCHAR(120) NOT NULL,
    kind        VARCHAR(20)  NOT NULL
                CHECK (kind IN ('STAFF', 'ROOM', 'EQUIPMENT', 'BUSINESS')),
    capacity    INTEGER      NOT NULL DEFAULT 1 CHECK (capacity BETWEEN 1 AND 100),
    active      BOOLEAN      NOT NULL DEFAULT true,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    UNIQUE (business_id, id)
);
CREATE INDEX resources_business_active ON resources (business_id, active);

CREATE TABLE service_resources (
    business_id  UUID NOT NULL REFERENCES businesses(id),
    service_id   UUID NOT NULL,
    resource_id  UUID NOT NULL,
    PRIMARY KEY (service_id, resource_id),
    FOREIGN KEY (business_id, service_id)
        REFERENCES services (business_id, id) ON DELETE CASCADE,
    FOREIGN KEY (business_id, resource_id)
        REFERENCES resources (business_id, id) ON DELETE CASCADE
);

CREATE TABLE working_hours (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id UUID    NOT NULL REFERENCES businesses(id),
    resource_id UUID,
    weekday     SMALLINT NOT NULL CHECK (weekday BETWEEN 1 AND 7),
    opens_at    TIME     NOT NULL,
    closes_at   TIME     NOT NULL CHECK (closes_at > opens_at),
    FOREIGN KEY (business_id, resource_id)
        REFERENCES resources (business_id, id) ON DELETE CASCADE
);
CREATE INDEX working_hours_lookup ON working_hours (business_id, weekday);

CREATE TABLE schedule_exceptions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id  UUID         NOT NULL REFERENCES businesses(id),
    resource_id  UUID,
    local_date   DATE         NOT NULL,
    starts_at    TIME         NOT NULL,
    ends_at      TIME         NOT NULL CHECK (ends_at > starts_at),
    kind         VARCHAR(10)  NOT NULL CHECK (kind IN ('OPEN', 'CLOSED')),
    reason       VARCHAR(200),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    FOREIGN KEY (business_id, resource_id)
        REFERENCES resources (business_id, id) ON DELETE CASCADE
);
CREATE INDEX schedule_exceptions_lookup
    ON schedule_exceptions (business_id, local_date);

CREATE TABLE booking_policies (
    business_id             UUID PRIMARY KEY REFERENCES businesses(id) ON DELETE CASCADE,
    advance_days             INTEGER NOT NULL DEFAULT 90 CHECK (advance_days BETWEEN 1 AND 730),
    minimum_notice_minutes   INTEGER NOT NULL DEFAULT 60 CHECK (minimum_notice_minutes BETWEEN 0 AND 10080),
    hold_minutes             INTEGER NOT NULL DEFAULT 720 CHECK (hold_minutes BETWEEN 1 AND 10080),
    updated_at               TIMESTAMPTZ NOT NULL DEFAULT now()
);

DO $$
DECLARE table_name TEXT;
BEGIN
    FOREACH table_name IN ARRAY ARRAY[
        'services', 'resources', 'service_resources', 'working_hours',
        'schedule_exceptions', 'booking_policies'
    ]
    LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', table_name);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', table_name);
        EXECUTE format(
            'CREATE POLICY %I ON %I FOR ALL USING (
                business_id = NULLIF(current_setting(''app.business_id'', true), '''')::uuid
                OR current_setting(''app.is_admin'', true) = ''true''
            ) WITH CHECK (
                business_id = NULLIF(current_setting(''app.business_id'', true), '''')::uuid
                OR current_setting(''app.is_admin'', true) = ''true''
            )',
            table_name || '_tenant', table_name
        );
    END LOOP;
END $$;

CREATE POLICY services_public_read ON services FOR SELECT
    USING (
        active
        AND EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = services.business_id AND b.status = 'PUBLISHED'
        )
    );

CREATE POLICY resources_public_read ON resources FOR SELECT
    USING (
        active
        AND EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = resources.business_id AND b.status = 'PUBLISHED'
        )
    );

CREATE POLICY service_resources_public_read ON service_resources FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = service_resources.business_id AND b.status = 'PUBLISHED'
        )
    );

CREATE POLICY working_hours_public_read ON working_hours FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = working_hours.business_id AND b.status = 'PUBLISHED'
        )
    );

CREATE POLICY schedule_exceptions_public_read ON schedule_exceptions FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = schedule_exceptions.business_id AND b.status = 'PUBLISHED'
        )
    );

CREATE POLICY booking_policies_public_read ON booking_policies FOR SELECT
    USING (
        EXISTS (
            SELECT 1 FROM businesses b
            WHERE b.id = booking_policies.business_id AND b.status = 'PUBLISHED'
        )
    );
