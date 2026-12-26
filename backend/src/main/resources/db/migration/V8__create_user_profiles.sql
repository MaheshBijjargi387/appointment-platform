CREATE TABLE user_profiles (
    user_id       UUID PRIMARY KEY REFERENCES users(id),
    title         VARCHAR(10)  NOT NULL,
    first_name    VARCHAR(60)  NOT NULL,
    middle_name   VARCHAR(60),
    last_name     VARCHAR(60)  NOT NULL,
    email         VARCHAR(255) NOT NULL,
    date_of_birth DATE,
    gender        VARCHAR(20),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);