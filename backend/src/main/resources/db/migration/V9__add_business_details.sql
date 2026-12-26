ALTER TABLE businesses
    ADD COLUMN designation       VARCHAR(100),
    ADD COLUMN short_description VARCHAR(200),
    ADD COLUMN website           VARCHAR(255),
    ADD COLUMN business_email    VARCHAR(255),
    ADD COLUMN experience_years  INTEGER CHECK (experience_years BETWEEN 0 AND 80),
    ADD COLUMN languages         VARCHAR(200),
    ADD COLUMN country           VARCHAR(60) NOT NULL DEFAULT 'India',
    ADD COLUMN state             VARCHAR(100),
    ADD COLUMN area              VARCHAR(100),
    ADD COLUMN pin_code          VARCHAR(10),
    ADD COLUMN maps_link         VARCHAR(500),
    ADD COLUMN online_service    BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN home_visit        BOOLEAN NOT NULL DEFAULT false;