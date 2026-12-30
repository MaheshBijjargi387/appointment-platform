package com.mahesh.appointments.common;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class TenantContext {

    private final JdbcClient db;

    public void setUser(UUID userId) {
        set("app.user_id", userId.toString());
    }

    public void setBusiness(UUID businessId) {
        set("app.business_id", businessId.toString());
    }

    public void setAdmin() {
        set("app.is_admin", "true");
    }

    public void requireOwner(UUID businessId, UUID userId) {
        setUser(userId);
        boolean owner = db.sql("SELECT count(*) FROM businesses WHERE id = ? AND owner_id = ?")
                .params(businessId, userId).query(Integer.class).single() > 0;
        if (!owner) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Business not found");
        }
        setBusiness(businessId);
    }

    private void set(String key, String value) {
        db.sql("SELECT set_config(?, ?, true)")
                .params(key, value).query(String.class).single();
    }
}
