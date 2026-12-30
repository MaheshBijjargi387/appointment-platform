ALTER TABLE businesses ENABLE ROW LEVEL SECURITY;
ALTER TABLE businesses FORCE ROW LEVEL SECURITY;

CREATE POLICY businesses_select_tenant
    ON businesses FOR SELECT
    USING (
        owner_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR status = 'PUBLISHED'
        OR current_setting('app.is_admin', true) = 'true'
    );

CREATE POLICY businesses_insert_tenant
    ON businesses FOR INSERT
    WITH CHECK (
        owner_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    );

CREATE POLICY businesses_update_tenant
    ON businesses FOR UPDATE
    USING (
        owner_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    )
    WITH CHECK (
        owner_id = NULLIF(current_setting('app.user_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    );

ALTER TABLE form_submissions ENABLE ROW LEVEL SECURITY;
ALTER TABLE form_submissions FORCE ROW LEVEL SECURITY;

CREATE POLICY form_submissions_tenant
    ON form_submissions
    USING (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    )
    WITH CHECK (
        business_id = NULLIF(current_setting('app.business_id', true), '')::uuid
        OR current_setting('app.is_admin', true) = 'true'
    );
