package com.mahesh.appointments;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class TenantIsolationTests {

    @Autowired
    private JdbcClient db;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void businessRowsAreOnlyVisibleToTheirOwnerOrPlatformAdmin() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            UUID ownerId = UUID.randomUUID();
            UUID otherUserId = UUID.randomUUID();
            UUID categoryId = db.sql("SELECT id FROM categories ORDER BY name LIMIT 1")
                    .query(UUID.class).single();
            db.sql("""
                    INSERT INTO users (id, full_name, mobile, password_hash, status)
                    VALUES (?, 'Tenant test', ?, 'test-hash', 'ACTIVE')
                    """)
                    .params(ownerId, "6" + UUID.randomUUID().toString().replace("-", "").substring(0, 9))
                    .update();

            setContext("app.user_id", ownerId.toString());
            UUID businessId = db.sql("""
                    INSERT INTO businesses
                        (owner_id, category_id, name, slug, phone, address, city, status)
                    VALUES (?, ?, 'Tenant test', ?, '6000000000', 'Test address', 'Test city',
                            'PENDING_VERIFICATION')
                    RETURNING id
                    """)
                    .params(ownerId, categoryId, "tenant-test-" + UUID.randomUUID())
                    .query(UUID.class).single();

            assertEquals(1, countBusiness(businessId));

            setContext("app.user_id", otherUserId.toString());
            assertEquals(0, countBusiness(businessId));

            setContext("app.is_admin", "true");
            assertEquals(1, countBusiness(businessId));
            status.setRollbackOnly();
        });
    }

    private int countBusiness(UUID businessId) {
        return db.sql("SELECT count(*) FROM businesses WHERE id = ?")
                .param(businessId).query(Integer.class).single();
    }

    private void setContext(String key, String value) {
        db.sql("SELECT set_config(?, ?, true)").params(key, value).query(String.class).single();
    }
}
