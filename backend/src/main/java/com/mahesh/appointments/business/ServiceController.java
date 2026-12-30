package com.mahesh.appointments.business;

import com.mahesh.appointments.common.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
public class ServiceController {

    private final JdbcClient db;
    private final TenantContext tenant;

    enum DeliveryMode { AT_BUSINESS, AT_CUSTOMER, ONLINE }
    enum ConfirmationMode { MANUAL, AUTOMATIC }
    enum ResourceKind { STAFF, ROOM, EQUIPMENT, BUSINESS }

    record ServiceRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 2000) String description,
            @Min(5) @Max(480) int durationMinutes,
            @Min(0) @Max(120) int bufferMinutes,
            @PositiveOrZero long priceMinor,
            @NotNull DeliveryMode deliveryMode,
            @NotNull ConfirmationMode confirmationMode) {
    }

    record ResourceRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull ResourceKind kind,
            @Min(1) @Max(100) int capacity) {
    }

    record ResourceAssignmentsRequest(@NotEmpty List<@NotNull UUID> resourceIds) {
    }

    @GetMapping("/v1/businesses/{businessId}/services")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        return db.sql("""
                SELECT id, name, description, duration_minutes, buffer_minutes, price_minor,
                       delivery_mode, confirmation_mode, active, created_at
                FROM services WHERE business_id = ? ORDER BY created_at, id
                """)
                .param(businessId).query().listOfRows();
    }

    @PostMapping("/v1/businesses/{businessId}/services")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@PathVariable UUID businessId,
                                      @Valid @RequestBody ServiceRequest request,
                                      Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        UUID resourceId = ensureBusinessResource(businessId);
        UUID id = db.sql("""
                INSERT INTO services
                    (business_id, name, description, duration_minutes, buffer_minutes,
                     price_minor, delivery_mode, confirmation_mode)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """)
                .params(businessId, request.name().trim(), request.description(),
                        request.durationMinutes(), request.bufferMinutes(), request.priceMinor(),
                        request.deliveryMode().name(), request.confirmationMode().name())
                .query(UUID.class).single();
        db.sql("""
                INSERT INTO service_resources (business_id, service_id, resource_id)
                VALUES (?, ?, ?)
                """)
                .params(businessId, id, resourceId).update();
        return Map.of("id", id, "name", request.name().trim(), "active", true);
    }

    @PutMapping("/v1/businesses/{businessId}/services/{serviceId}")
    @Transactional
    public Map<String, Object> update(@PathVariable UUID businessId, @PathVariable UUID serviceId,
                                      @Valid @RequestBody ServiceRequest request,
                                      Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        int updated = db.sql("""
                UPDATE services
                SET name = ?, description = ?, duration_minutes = ?, buffer_minutes = ?,
                    price_minor = ?, delivery_mode = ?, confirmation_mode = ?, updated_at = now()
                WHERE business_id = ? AND id = ?
                """)
                .params(request.name().trim(), request.description(), request.durationMinutes(),
                        request.bufferMinutes(), request.priceMinor(), request.deliveryMode().name(),
                        request.confirmationMode().name(), businessId, serviceId)
                .update();
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found");
        }
        return Map.of("id", serviceId, "name", request.name().trim());
    }

    @PatchMapping("/v1/businesses/{businessId}/services/{serviceId}/active")
    @Transactional
    public Map<String, Object> setActive(@PathVariable UUID businessId, @PathVariable UUID serviceId,
                                         @RequestParam boolean active, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        int updated = db.sql("UPDATE services SET active = ?, updated_at = now() WHERE business_id = ? AND id = ?")
                .params(active, businessId, serviceId).update();
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found");
        }
        return Map.of("id", serviceId, "active", active);
    }

    @GetMapping("/v1/businesses/{businessId}/services/{serviceId}/resources")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> serviceResources(@PathVariable UUID businessId,
                                                       @PathVariable UUID serviceId,
                                                       Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        requireService(businessId, serviceId);
        return db.sql("""
                SELECT r.id, r.name, r.kind, r.capacity
                FROM resources r
                JOIN service_resources sr ON sr.resource_id = r.id AND sr.business_id = r.business_id
                WHERE sr.business_id = ? AND sr.service_id = ? AND r.active
                ORDER BY r.name, r.id
                """)
                .params(businessId, serviceId).query().listOfRows();
    }

    @PutMapping("/v1/businesses/{businessId}/services/{serviceId}/resources")
    @Transactional
    public Map<String, Object> assignResources(@PathVariable UUID businessId,
                                                @PathVariable UUID serviceId,
                                                @Valid @RequestBody ResourceAssignmentsRequest request,
                                                Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        requireService(businessId, serviceId);
        if (request.resourceIds().stream().distinct().count() != request.resourceIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate resource");
        }
        for (UUID resourceId : request.resourceIds()) {
            boolean exists = db.sql("""
                    SELECT count(*) FROM resources WHERE id = ? AND business_id = ? AND active
                    """)
                    .params(resourceId, businessId).query(Integer.class).single() > 0;
            if (!exists) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown resource");
            }
        }
        db.sql("DELETE FROM service_resources WHERE business_id = ? AND service_id = ?")
                .params(businessId, serviceId).update();
        for (UUID resourceId : request.resourceIds()) {
            db.sql("""
                    INSERT INTO service_resources (business_id, service_id, resource_id)
                    VALUES (?, ?, ?)
                    """)
                    .params(businessId, serviceId, resourceId).update();
        }
        return Map.of("serviceId", serviceId, "resourceIds", request.resourceIds());
    }

    @GetMapping("/v1/businesses/{businessId}/resources")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> resources(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        return db.sql("""
                SELECT id, name, kind, capacity, active, created_at
                FROM resources WHERE business_id = ? ORDER BY created_at, id
                """)
                .param(businessId).query().listOfRows();
    }

    @PostMapping("/v1/businesses/{businessId}/resources")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createResource(@PathVariable UUID businessId,
                                               @Valid @RequestBody ResourceRequest request,
                                               Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        UUID id = db.sql("""
                INSERT INTO resources (business_id, name, kind, capacity)
                VALUES (?, ?, ?, ?) RETURNING id
                """)
                .params(businessId, request.name().trim(), request.kind().name(), request.capacity())
                .query(UUID.class).single();
        return Map.of("id", id, "name", request.name().trim(), "kind", request.kind());
    }

    @GetMapping("/v1/public/businesses/{slug}/services")
    public List<Map<String, Object>> publicServices(@PathVariable String slug) {
        return db.sql("""
                SELECT s.id, s.name, s.description, s.duration_minutes, s.buffer_minutes,
                       s.price_minor, s.delivery_mode, s.confirmation_mode, b.currency
                FROM services s
                JOIN businesses b ON b.id = s.business_id
                WHERE b.slug = ? AND b.status = 'PUBLISHED' AND s.active
                ORDER BY s.name, s.id
                """)
                .param(slug).query().listOfRows();
    }

    private UUID ensureBusinessResource(UUID businessId) {
        return db.sql("""
                SELECT id FROM resources
                WHERE business_id = ? AND kind = 'BUSINESS' AND active
                ORDER BY created_at LIMIT 1
                """)
                .param(businessId).query(UUID.class).optional()
                .orElseGet(() -> db.sql("""
                        INSERT INTO resources (business_id, name, kind, capacity)
                        SELECT id, name, 'BUSINESS', 1 FROM businesses WHERE id = ?
                        RETURNING id
                        """)
                        .param(businessId).query(UUID.class).single());
    }

    private void requireService(UUID businessId, UUID serviceId) {
        boolean exists = db.sql("SELECT count(*) FROM services WHERE business_id = ? AND id = ?")
                .params(businessId, serviceId).query(Integer.class).single() > 0;
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Service not found");
        }
    }

    private UUID userId(Authentication auth) {
        return UUID.fromString(auth.getName());
    }
}
