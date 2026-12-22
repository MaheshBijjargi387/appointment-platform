ALTER TABLE users ADD COLUMN platform_admin BOOLEAN NOT NULL DEFAULT false;

CREATE TABLE categories (
    id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    parent_id             UUID REFERENCES categories(id),
    name                  VARCHAR(100) NOT NULL,
    slug                  VARCHAR(120) NOT NULL UNIQUE,
    active                BOOLEAN NOT NULL DEFAULT true,
    requires_verification BOOLEAN NOT NULL DEFAULT false
);