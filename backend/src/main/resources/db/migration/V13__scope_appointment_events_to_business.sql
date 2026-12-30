ALTER TABLE appointments
    ADD CONSTRAINT appointments_business_id_id_key UNIQUE (business_id, id);

ALTER TABLE appointment_events
    DROP CONSTRAINT appointment_events_appointment_id_fkey,
    ADD CONSTRAINT appointment_events_business_appointment_fkey
        FOREIGN KEY (business_id, appointment_id)
        REFERENCES appointments (business_id, id) ON DELETE CASCADE;
