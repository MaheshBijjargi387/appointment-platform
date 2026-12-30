ALTER TABLE appointments
    ADD COLUMN intake_version_id UUID REFERENCES form_versions(id),
    ADD COLUMN intake_answers JSONB NOT NULL DEFAULT '{}'::jsonb;
