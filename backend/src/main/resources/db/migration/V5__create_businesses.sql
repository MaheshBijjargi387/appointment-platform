CREATE TABLE businesses (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_id    UUID         NOT NULL REFERENCES users(id),
    category_id UUID         NOT NULL REFERENCES categories(id),
    name        VARCHAR(150) NOT NULL,
    slug        VARCHAR(180) NOT NULL UNIQUE,
    description VARCHAR(2000),
    phone       VARCHAR(15)  NOT NULL,
    address     VARCHAR(300) NOT NULL,
    city        VARCHAR(100) NOT NULL,
    status      VARCHAR(30)  NOT NULL CHECK (status IN ('PENDING_VERIFICATION', 'PUBLISHED')),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX businesses_owner ON businesses (owner_id);

CREATE TABLE form_submissions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    version_id  UUID        NOT NULL REFERENCES form_versions(id),
    business_id UUID        NOT NULL REFERENCES businesses(id),
    answers     JSONB       NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);