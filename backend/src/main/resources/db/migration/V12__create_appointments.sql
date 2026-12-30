CREATE TABLE appointments (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id     UUID NOT NULL REFERENCES businesses(id),
    service_id      UUID NOT NULL,
    resource_id     UUID NOT NULL,
    customer_id     UUID NOT NULL REFERENCES users(id),
    starts_at       TIMESTAMPTZ NOT NULL,
    ends_at         TIMESTAMPTZ NOT NULL,
    blocked_until   TIMESTAMPTZ NOT NULL,
    status          VARCHAR(20) NOT NULL
                    CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED', 'REJECTED', 'COMPLETED', 'EXPIRED')),
    hold_expires_at TIMESTAMPTZ,
    price_minor     BIGINT NOT NULL CHECK (price_minor >= 0),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK (ends_at > starts_at),
    CHECK (blocked_until >= ends_at),
    CHECK (
        (status = 'PENDING' AND hold_expires_at IS NOT NULL)
        OR (status <> 'PENDING' AND hold_expires_at IS NULL)
    ),
    FOREIGN KEY (business_id, service_id) REFERENCES services (business_id, id),
    FOREIGN KEY (business_id, resource_id) REFERENCES resources (business_id, id)
);

CREATE INDEX appointments_customer_recent
    ON appointments (customer_id, starts_at DESC);
CREATE INDEX appointments_business_upcoming
    ON appointments (business_id, starts_at)
    WHERE status IN ('PENDING', 'CONFIRMED');

CREATE FUNCTION prevent_appointment_overbooking() RETURNS trigger
    LANGUAGE plpgsql
AS $$
DECLARE
    resource_capacity INTEGER;
    overlapping_count INTEGER;
BEGIN
    IF NEW.status NOT IN ('PENDING', 'CONFIRMED') THEN
        RETURN NEW;
    END IF;

    SELECT capacity INTO resource_capacity
    FROM resources
    WHERE id = NEW.resource_id AND business_id = NEW.business_id
    FOR UPDATE;

    SELECT count(*) INTO overlapping_count
    FROM appointments
    WHERE resource_id = NEW.resource_id
      AND id <> NEW.id
      AND starts_at < NEW.blocked_until
      AND blocked_until > NEW.starts_at
      AND (
          status = 'CONFIRMED'
          OR (status = 'PENDING' AND hold_expires_at > now())
      );

    IF overlapping_count >= resource_capacity THEN
        RAISE EXCEPTION 'Appointment resource is fully booked'
            USING ERRCODE = '23P01';
    END IF;

    RETURN NEW;
END;
$$;

CREATE TRIGGER appointments_prevent_overbooking
    BEFORE INSERT OR UPDATE OF resource_id, starts_at, blocked_until, status
    ON appointments
    FOR EACH ROW
    EXECUTE FUNCTION prevent_appointment_overbooking();

CREATE TABLE appointment_events (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    business_id     UUID NOT NULL REFERENCES businesses(id),
    appointment_id  UUID NOT NULL REFERENCES appointments(id) ON DELETE CASCADE,
    actor_id        UUID REFERENCES users(id),
    status          VARCHAR(20) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX appointment_events_appointment
    ON appointment_events (appointment_id, created_at, id);

ALTER TABLE appointments ENABLE ROW LEVEL SECURITY;
ALTER TABLE appointments FORCE ROW LEVEL SECURITY;
CREATE POLICY appointments_tenant ON appointments FOR ALL
    USING (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR customer_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    )
    WITH CHECK (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR customer_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    );

ALTER TABLE appointment_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE appointment_events FORCE ROW LEVEL SECURITY;
CREATE POLICY appointment_events_tenant ON appointment_events FOR ALL
    USING (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR actor_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    )
    WITH CHECK (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR actor_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    );
