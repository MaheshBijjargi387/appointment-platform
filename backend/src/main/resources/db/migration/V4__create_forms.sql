-- One form per category and purpose
CREATE TABLE form_definitions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    category_id UUID        NOT NULL REFERENCES categories(id),
    purpose     VARCHAR(20) NOT NULL CHECK (purpose IN ('REGISTRATION', 'APPOINTMENT')),
    UNIQUE (category_id, purpose)
);

-- Editing a published form creates a new version, so old answers stay readable
CREATE TABLE form_versions (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    definition_id UUID        NOT NULL REFERENCES form_definitions(id),
    version       INTEGER     NOT NULL,
    status        VARCHAR(20) NOT NULL DEFAULT 'DRAFT'
                  CHECK (status IN ('DRAFT', 'PUBLISHED', 'RETIRED')),
    UNIQUE (definition_id, version)
);

CREATE UNIQUE INDEX one_published_version
    ON form_versions (definition_id) WHERE status = 'PUBLISHED';

CREATE TABLE form_sections (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id UUID         NOT NULL REFERENCES form_versions(id),
    title      VARCHAR(100) NOT NULL,
    position   INTEGER      NOT NULL,
    UNIQUE (id, version_id)
);

CREATE TABLE form_fields (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id UUID         NOT NULL,
    section_id UUID         NOT NULL,
    field_key  VARCHAR(60)  NOT NULL,
    label      VARCHAR(150) NOT NULL,
    field_type VARCHAR(20)  NOT NULL CHECK (field_type IN (
                   'TEXT', 'TEXTAREA', 'NUMBER', 'EMAIL', 'MOBILE', 'DATE',
                   'DROPDOWN', 'MULTI_SELECT', 'RADIO', 'CHECKBOX',
                   'IMAGE', 'FILE', 'ADDRESS', 'URL')),
    required   BOOLEAN      NOT NULL DEFAULT false,
    options    JSONB,       -- choices for dropdowns, radios, checkboxes
    validation JSONB,       -- for example {"maxLength": 50}
    visibility JSONB,       -- conditional display rule
    position   INTEGER      NOT NULL,
    FOREIGN KEY (section_id, version_id) REFERENCES form_sections (id, version_id),
    UNIQUE (version_id, field_key)
);