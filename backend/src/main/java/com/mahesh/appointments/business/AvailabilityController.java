package com.mahesh.appointments.business;

import com.mahesh.appointments.common.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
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
public class AvailabilityController {

    private final JdbcClient db;
    private final TenantContext tenant;

    enum ExceptionKind { OPEN, CLOSED }

    record WorkingHour(
            @Min(1) @Max(7) int weekday,
            @NotNull LocalTime opensAt,
            @NotNull LocalTime closesAt) {
    }

    record WorkingHoursRequest(@NotNull List<@Valid WorkingHour> hours) {
    }

    record ExceptionRequest(
            UUID resourceId,
            @NotNull LocalDate date,
            @NotNull LocalTime startsAt,
            @NotNull LocalTime endsAt,
            @NotNull ExceptionKind kind,
            @Size(max = 200) String reason) {
    }

    record PolicyRequest(
            @Min(1) @Max(730) int advanceDays,
            @Min(0) @Max(10080) int minimumNoticeMinutes,
            @Min(1) @Max(10080) int holdMinutes) {
    }

    @GetMapping("/v1/businesses/{businessId}/availability/working-hours")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> workingHours(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        return db.sql("""
                SELECT weekday, opens_at, closes_at
                FROM working_hours
                WHERE business_id = ? AND resource_id IS NULL
                ORDER BY weekday, opens_at
                """)
                .param(businessId).query().listOfRows();
    }

    @PutMapping("/v1/businesses/{businessId}/availability/working-hours")
    @Transactional
    public Map<String, Object> saveWorkingHours(@PathVariable UUID businessId,
                                                 @Valid @RequestBody WorkingHoursRequest request,
                                                 Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        validateHours(request.hours());
        db.sql("DELETE FROM working_hours WHERE business_id = ? AND resource_id IS NULL")
                .param(businessId).update();
        for (WorkingHour hour : request.hours()) {
            db.sql("""
                    INSERT INTO working_hours (business_id, weekday, opens_at, closes_at)
                    VALUES (?, ?, ?, ?)
                    """)
                    .params(businessId, hour.weekday(), hour.opensAt(), hour.closesAt())
                    .update();
        }
        return Map.of("saved", request.hours().size());
    }

    @PostMapping("/v1/businesses/{businessId}/availability/exceptions")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> addException(@PathVariable UUID businessId,
                                             @Valid @RequestBody ExceptionRequest request,
                                             Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        if (!request.endsAt().isAfter(request.startsAt())) {
            throw bad("The end time must be after the start time");
        }
        if (request.resourceId() != null) {
            boolean resourceExists = db.sql("""
                    SELECT count(*) FROM resources WHERE id = ? AND business_id = ? AND active
                    """)
                    .params(request.resourceId(), businessId).query(Integer.class).single() > 0;
            if (!resourceExists) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown resource");
            }
        }
        UUID id = db.sql("""
                INSERT INTO schedule_exceptions
                    (business_id, resource_id, local_date, starts_at, ends_at, kind, reason)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """)
                .params(businessId, request.resourceId(), request.date(), request.startsAt(),
                        request.endsAt(), request.kind().name(), request.reason())
                .query(UUID.class).single();
        return Map.of("id", id, "date", request.date(), "kind", request.kind());
    }

    @GetMapping("/v1/businesses/{businessId}/availability/exceptions")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> exceptions(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        return db.sql("""
                SELECT id, resource_id, local_date, starts_at, ends_at, kind, reason
                FROM schedule_exceptions
                WHERE business_id = ? AND local_date >= CURRENT_DATE
                ORDER BY local_date, starts_at, id
                """)
                .param(businessId).query().listOfRows();
    }

    @DeleteMapping("/v1/businesses/{businessId}/availability/exceptions/{exceptionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteException(@PathVariable UUID businessId, @PathVariable UUID exceptionId,
                                Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        int deleted = db.sql("""
                DELETE FROM schedule_exceptions WHERE business_id = ? AND id = ?
                """)
                .params(businessId, exceptionId).update();
        if (deleted == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Schedule exception not found");
        }
    }

    @GetMapping("/v1/businesses/{businessId}/availability/policy")
    @Transactional(readOnly = true)
    public Map<String, Object> policy(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        return db.sql("""
                SELECT advance_days, minimum_notice_minutes, hold_minutes
                FROM booking_policies WHERE business_id = ?
                """)
                .param(businessId)
                .query((rs, row) -> Map.<String, Object>of(
                        "advance_days", rs.getInt("advance_days"),
                        "minimum_notice_minutes", rs.getInt("minimum_notice_minutes"),
                        "hold_minutes", rs.getInt("hold_minutes")))
                .list().stream().findFirst()
                .orElseGet(() -> Map.of("advance_days", 90, "minimum_notice_minutes", 60, "hold_minutes", 720));
    }

    @PutMapping("/v1/businesses/{businessId}/availability/policy")
    @Transactional
    public Map<String, Object> savePolicy(@PathVariable UUID businessId,
                                           @Valid @RequestBody PolicyRequest request,
                                           Authentication auth) {
        tenant.requireOwner(businessId, userId(auth));
        db.sql("""
                INSERT INTO booking_policies (business_id, advance_days, minimum_notice_minutes, hold_minutes)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (business_id) DO UPDATE SET
                    advance_days = EXCLUDED.advance_days,
                    minimum_notice_minutes = EXCLUDED.minimum_notice_minutes,
                    hold_minutes = EXCLUDED.hold_minutes,
                    updated_at = now()
                """)
                .params(businessId, request.advanceDays(), request.minimumNoticeMinutes(), request.holdMinutes())
                .update();
        return Map.of("advanceDays", request.advanceDays(),
                "minimumNoticeMinutes", request.minimumNoticeMinutes(),
                "holdMinutes", request.holdMinutes());
    }

    @GetMapping("/v1/public/businesses/{slug}/availability/working-hours")
    public List<Map<String, Object>> publicWorkingHours(@PathVariable String slug) {
        return db.sql("""
                SELECT wh.weekday, wh.opens_at, wh.closes_at, b.time_zone
                FROM working_hours wh
                JOIN businesses b ON b.id = wh.business_id
                WHERE b.slug = ? AND b.status = 'PUBLISHED' AND wh.resource_id IS NULL
                ORDER BY wh.weekday, wh.opens_at
                """)
                .param(slug).query().listOfRows();
    }

    private void validateHours(List<WorkingHour> hours) {
        List<WorkingHour> sorted = hours.stream()
                .sorted(Comparator.comparingInt(WorkingHour::weekday).thenComparing(WorkingHour::opensAt))
                .toList();
        WorkingHour previous = null;
        for (WorkingHour hour : sorted) {
            if (!hour.closesAt().isAfter(hour.opensAt())) {
                throw bad("Closing time must be after opening time");
            }
            if (previous != null && previous.weekday() == hour.weekday()
                    && hour.opensAt().isBefore(previous.closesAt())) {
                throw bad("Working hours cannot overlap");
            }
            previous = hour;
        }
    }

    private UUID userId(Authentication auth) {
        return UUID.fromString(auth.getName());
    }

    private ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
