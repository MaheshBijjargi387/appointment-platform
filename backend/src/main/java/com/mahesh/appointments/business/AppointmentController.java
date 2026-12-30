package com.mahesh.appointments.business;

import com.mahesh.appointments.common.TenantContext;
import com.mahesh.appointments.forms.FormSubmissionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@RestController
@RequiredArgsConstructor
public class AppointmentController {

    private static final int SLOT_INTERVAL_MINUTES = 15;

    private final JdbcClient db;
    private final TenantContext tenant;
    private final FormSubmissionService submissions;
    private final JsonMapper json;

    record BookingRequest(
            @NotNull UUID serviceId,
            @NotNull UUID resourceId,
            @NotNull LocalDate date,
            @NotNull LocalTime startTime,
            Map<String, Object> answers) {
        public BookingRequest(UUID serviceId, UUID resourceId, LocalDate date, LocalTime startTime) {
            this(serviceId, resourceId, date, startTime, Map.of());
        }
    }

    record StatusRequest(@NotNull AppointmentStatus status) {
    }

    enum AppointmentStatus { PENDING, CONFIRMED, CANCELLED, REJECTED, COMPLETED }

    private record Schedule(
            UUID businessId,
            UUID categoryId,
            UUID serviceId,
            String timeZone,
            String currency,
            int durationMinutes,
            int bufferMinutes,
            long priceMinor,
            String confirmationMode,
            int advanceDays,
            int minimumNoticeMinutes,
            int holdMinutes) {
    }

    private record Resource(UUID id, String name, int capacity) {
    }

    private record TimeWindow(LocalTime startsAt, LocalTime endsAt) {
    }

    private record ExceptionWindow(LocalTime startsAt, LocalTime endsAt, String kind) {
    }

    private record Occupied(Instant startsAt, Instant blockedUntil, Instant holdExpiresAt) {
        boolean activeAt(Instant now) {
            return holdExpiresAt == null || holdExpiresAt.isAfter(now);
        }

        boolean overlaps(Instant start, Instant end, Instant now) {
            return activeAt(now) && startsAt.isBefore(end) && blockedUntil.isAfter(start);
        }
    }

    @GetMapping("/v1/public/businesses/{slug}/availability/slots")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> slots(
            @PathVariable String slug,
            @RequestParam UUID serviceId,
            @RequestParam LocalDate date) {
        Schedule schedule = loadSchedule(slug, serviceId);
        tenant.setBusiness(schedule.businessId());
        return calculateSlots(schedule, date);
    }

    @PostMapping("/v1/public/businesses/{slug}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> book(
            @PathVariable String slug,
            @Valid @RequestBody BookingRequest request,
            Authentication authentication) {
        UUID customerId = UUID.fromString(authentication.getName());
        Schedule schedule = loadSchedule(slug, request.serviceId());
        tenant.setUser(customerId);
        tenant.setBusiness(schedule.businessId());

        db.sql("""
                WITH expired AS (
                    UPDATE appointments
                    SET status = 'EXPIRED', hold_expires_at = NULL, updated_at = now()
                    WHERE business_id = ? AND status = 'PENDING' AND hold_expires_at <= now()
                    RETURNING id, business_id
                )
                INSERT INTO appointment_events (business_id, appointment_id, status)
                SELECT business_id, id, 'EXPIRED' FROM expired
                """)
                .param(schedule.businessId()).update();

        boolean resourceExists = db.sql("""
                SELECT r.id FROM resources r
                JOIN service_resources sr ON sr.resource_id = r.id AND sr.business_id = r.business_id
                WHERE r.id = ? AND r.business_id = ? AND sr.service_id = ? AND r.active
                FOR UPDATE OF r
                """)
                .params(request.resourceId(), schedule.businessId(), schedule.serviceId())
                .query(UUID.class).optional().isPresent();
        if (!resourceExists) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This resource is not available for the service");
        }

        boolean slotAvailable = calculateSlots(schedule, request.date()).stream().anyMatch(slot ->
                slot.get("resourceId").equals(request.resourceId().toString())
                        && slot.get("startTime").equals(request.startTime().toString()));
        if (!slotAvailable) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That appointment time is no longer available");
        }

        ZoneId zone = ZoneId.of(schedule.timeZone());
        ZonedDateTime startsAt = LocalDateTime.of(request.date(), request.startTime()).atZone(zone);
        Instant end = startsAt.plusMinutes(schedule.durationMinutes()).toInstant();
        Instant blockedUntil = startsAt.plusMinutes(schedule.durationMinutes() + schedule.bufferMinutes()).toInstant();
        Instant now = Instant.now();
        boolean autoConfirm = "AUTOMATIC".equals(schedule.confirmationMode()) && schedule.priceMinor() == 0;
        String status = autoConfirm ? "CONFIRMED" : "PENDING";
        Instant expiresAt = autoConfirm ? null : now.plusSeconds(schedule.holdMinutes() * 60L);

        UUID appointmentId;
        try {
            appointmentId = db.sql("""
                    INSERT INTO appointments
                        (business_id, service_id, resource_id, customer_id, starts_at, ends_at,
                         blocked_until, status, hold_expires_at, price_minor)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """)
                    .params(schedule.businessId(), schedule.serviceId(), request.resourceId(), customerId,
                            Timestamp.from(startsAt.toInstant()), Timestamp.from(end), Timestamp.from(blockedUntil),
                            status, expiresAt == null ? null : Timestamp.from(expiresAt), schedule.priceMinor())
                    .query(UUID.class).single();
        } catch (DataIntegrityViolationException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "That appointment time was just booked. Choose another time.", conflict);
        }

        submissions.saveAppointment(appointmentId, schedule.businessId(), schedule.categoryId(),
                request.answers() == null ? Map.of() : request.answers());

        db.sql("""
                INSERT INTO appointment_events (business_id, appointment_id, actor_id, status)
                VALUES (?, ?, ?, ?)
                """)
                .params(schedule.businessId(), appointmentId, customerId, status).update();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", appointmentId);
        result.put("status", status);
        result.put("startsAt", startsAt.toOffsetDateTime().toString());
        result.put("endsAt", startsAt.plusMinutes(schedule.durationMinutes()).toOffsetDateTime().toString());
        result.put("holdExpiresAt", expiresAt == null ? null : expiresAt.toString());
        result.put("priceMinor", schedule.priceMinor());
        result.put("currency", schedule.currency());
        return result;
    }

    @GetMapping("/v1/appointments/mine")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine(Authentication authentication) {
        UUID customerId = UUID.fromString(authentication.getName());
        tenant.setUser(customerId);
        return db.sql("""
                SELECT a.id, a.status, a.starts_at, a.ends_at, a.price_minor,
                       b.name AS business_name, b.slug AS business_slug, s.name AS service_name
                FROM appointments a
                LEFT JOIN businesses b ON b.id = a.business_id
                LEFT JOIN services s ON s.id = a.service_id
                WHERE a.customer_id = ?
                ORDER BY a.starts_at DESC
                """)
                .param(customerId).query().listOfRows();
    }

    @PostMapping("/v1/appointments/{appointmentId}/cancel")
    @Transactional
    public Map<String, Object> cancelMine(
            @PathVariable UUID appointmentId,
            Authentication authentication) {
        UUID customerId = UUID.fromString(authentication.getName());
        tenant.setUser(customerId);
        Map<String, Object> appointment = db.sql("""
                UPDATE appointments
                SET status = 'CANCELLED', hold_expires_at = NULL, updated_at = now()
                WHERE id = ? AND customer_id = ? AND status IN ('PENDING', 'CONFIRMED')
                RETURNING id, business_id
                """)
                .params(appointmentId, customerId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Appointment not found"));
        db.sql("""
                INSERT INTO appointment_events (business_id, appointment_id, actor_id, status)
                VALUES (?, ?, ?, 'CANCELLED')
                """)
                .params(appointment.get("business_id"), appointmentId, customerId).update();
        return Map.of("id", appointmentId, "status", "CANCELLED");
    }

    @GetMapping("/v1/businesses/{businessId}/appointments")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> forBusiness(
            @PathVariable UUID businessId,
            Authentication authentication) {
        tenant.requireOwner(businessId, UUID.fromString(authentication.getName()));
        return db.sql("""
                SELECT a.id, a.status, a.starts_at, a.ends_at, a.hold_expires_at, a.price_minor,
                       a.intake_answers, u.full_name AS customer_name, u.mobile AS customer_mobile,
                       s.name AS service_name, r.name AS resource_name
                FROM appointments a
                JOIN users u ON u.id = a.customer_id
                JOIN services s ON s.id = a.service_id
                JOIN resources r ON r.id = a.resource_id
                WHERE a.business_id = ?
                ORDER BY a.starts_at DESC
                """)
                .param(businessId)
                .query((rs, row) -> {
                    Map<String, Object> appointment = new LinkedHashMap<>();
                    appointment.put("id", rs.getObject("id", UUID.class));
                    appointment.put("status", rs.getString("status"));
                    appointment.put("starts_at", rs.getTimestamp("starts_at").toInstant().toString());
                    appointment.put("ends_at", rs.getTimestamp("ends_at").toInstant().toString());
                    Timestamp holdExpiresAt = rs.getTimestamp("hold_expires_at");
                    appointment.put("hold_expires_at", holdExpiresAt == null ? null : holdExpiresAt.toInstant().toString());
                    appointment.put("price_minor", rs.getLong("price_minor"));
                    appointment.put("intake_answers", parseAnswers(rs.getString("intake_answers")));
                    appointment.put("customer_name", rs.getString("customer_name"));
                    appointment.put("customer_mobile", rs.getString("customer_mobile"));
                    appointment.put("service_name", rs.getString("service_name"));
                    appointment.put("resource_name", rs.getString("resource_name"));
                    return appointment;
                })
                .list();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseAnswers(String value) {
        return json.readValue(value, Map.class);
    }

    @PatchMapping("/v1/businesses/{businessId}/appointments/{appointmentId}")
    @Transactional
    public Map<String, Object> updateStatus(
            @PathVariable UUID businessId,
            @PathVariable UUID appointmentId,
            @Valid @RequestBody StatusRequest request,
            Authentication authentication) {
        UUID ownerId = UUID.fromString(authentication.getName());
        tenant.requireOwner(businessId, ownerId);
        if (!Set.of("CONFIRMED", "CANCELLED", "REJECTED", "COMPLETED").contains(request.status().name())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported appointment status");
        }
        Map<String, Object> updated = db.sql("""
                UPDATE appointments
                SET status = ?, hold_expires_at = NULL, updated_at = now()
                WHERE business_id = ? AND id = ?
                  AND (
                      (status = 'PENDING' AND ? IN ('CONFIRMED', 'CANCELLED', 'REJECTED')
                          AND (? <> 'CONFIRMED' OR hold_expires_at > now()))
                      OR (status = 'CONFIRMED' AND ? IN ('CANCELLED', 'COMPLETED'))
                  )
                RETURNING id, status
                """)
                .params(request.status().name(), businessId, appointmentId,
                        request.status().name(), request.status().name(), request.status().name())
                .query().listOfRows().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "This appointment cannot transition to that status"));
        db.sql("""
                INSERT INTO appointment_events (business_id, appointment_id, actor_id, status)
                VALUES (?, ?, ?, ?)
                """)
                .params(businessId, appointmentId, ownerId, request.status().name()).update();
        return updated;
    }

    private Schedule loadSchedule(String slug, UUID serviceId) {
        return db.sql("""
                SELECT b.id AS business_id, b.category_id, b.time_zone, b.currency,
                       s.id AS service_id, s.duration_minutes, s.buffer_minutes, s.price_minor,
                       s.confirmation_mode,
                       COALESCE(p.advance_days, 90) AS advance_days,
                       COALESCE(p.minimum_notice_minutes, 60) AS minimum_notice_minutes,
                       COALESCE(p.hold_minutes, 720) AS hold_minutes
                FROM businesses b
                JOIN services s ON s.business_id = b.id
                LEFT JOIN booking_policies p ON p.business_id = b.id
                WHERE b.slug = ? AND b.status = 'PUBLISHED' AND s.id = ? AND s.active
                """)
                .params(slug, serviceId)
                .query((rs, row) -> new Schedule(
                        rs.getObject("business_id", UUID.class),
                        rs.getObject("category_id", UUID.class),
                        rs.getObject("service_id", UUID.class),
                        rs.getString("time_zone"),
                        rs.getString("currency").trim(),
                        rs.getInt("duration_minutes"),
                        rs.getInt("buffer_minutes"),
                        rs.getLong("price_minor"),
                        rs.getString("confirmation_mode"),
                        rs.getInt("advance_days"),
                        rs.getInt("minimum_notice_minutes"),
                        rs.getInt("hold_minutes")))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Business or service not found"));
    }

    private List<Map<String, Object>> calculateSlots(Schedule schedule, LocalDate date) {
        ZoneId zone = ZoneId.of(schedule.timeZone());
        LocalDate today = LocalDate.now(zone);
        if (date.isBefore(today) || date.isAfter(today.plusDays(schedule.advanceDays()))) {
            return List.of();
        }

        List<Resource> resources = db.sql("""
                SELECT r.id, r.name, r.capacity
                FROM resources r
                JOIN service_resources sr ON sr.resource_id = r.id AND sr.business_id = r.business_id
                WHERE sr.business_id = ? AND sr.service_id = ? AND r.active
                ORDER BY r.name, r.id
                """)
                .params(schedule.businessId(), schedule.serviceId())
                .query((rs, row) -> new Resource(
                        rs.getObject("id", UUID.class), rs.getString("name"), rs.getInt("capacity")))
                .list();
        if (resources.isEmpty()) {
            return List.of();
        }

        Instant now = Instant.now();
        Instant earliest = now.plusSeconds(schedule.minimumNoticeMinutes() * 60L);
        Instant dayStart = date.atStartOfDay(zone).toInstant();
        Instant dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant();
        Map<UUID, List<Occupied>> occupiedByResource = new LinkedHashMap<>();
        db.sql("""
                SELECT resource_id, starts_at, blocked_until, hold_expires_at
                FROM appointments
                WHERE business_id = ? AND starts_at < ? AND blocked_until > ?
                  AND (
                      status = 'CONFIRMED'
                      OR (status = 'PENDING' AND hold_expires_at > now())
                  )
                """)
                .params(schedule.businessId(), Timestamp.from(dayEnd), Timestamp.from(dayStart))
                .query((rs, row) -> {
                    UUID resourceId = rs.getObject("resource_id", UUID.class);
                    Instant holdExpiresAt = rs.getTimestamp("hold_expires_at") == null
                            ? null : rs.getTimestamp("hold_expires_at").toInstant();
                    return Map.entry(resourceId, new Occupied(
                            rs.getTimestamp("starts_at").toInstant(),
                            rs.getTimestamp("blocked_until").toInstant(),
                            holdExpiresAt));
                })
                .list()
                .forEach(row -> occupiedByResource.computeIfAbsent(row.getKey(), ignored -> new ArrayList<>())
                        .add(row.getValue()));

        List<Map<String, Object>> result = new ArrayList<>();
        for (Resource resource : resources) {
            List<TimeWindow> windows = loadWorkingWindows(schedule.businessId(), resource.id(), date);
            List<ExceptionWindow> exceptions = loadExceptions(schedule.businessId(), resource.id(), date);
            for (ExceptionWindow exception : exceptions) {
                if ("OPEN".equals(exception.kind())) {
                    windows.add(new TimeWindow(exception.startsAt(), exception.endsAt()));
                }
            }

            Set<LocalTime> seen = new HashSet<>();
            List<Occupied> occupied = occupiedByResource.getOrDefault(resource.id(), List.of());
            for (TimeWindow window : windows) {
                LocalDateTime cursor = LocalDateTime.of(date, window.startsAt());
                LocalDateTime closesAt = LocalDateTime.of(date, window.endsAt());
                while (!cursor.plusMinutes(schedule.durationMinutes() + schedule.bufferMinutes())
                        .isAfter(closesAt)) {
                    LocalDateTime slotStart = cursor;
                    LocalDateTime localEnd = cursor.plusMinutes(schedule.durationMinutes());
                    ZonedDateTime start = cursor.atZone(zone);
                    ZonedDateTime end = start.plusMinutes(schedule.durationMinutes());
                    ZonedDateTime blockedUntilZoned = start.plusMinutes(
                            schedule.durationMinutes() + schedule.bufferMinutes());
                    Instant startsAt = start.toInstant();
                    Instant endsAt = end.toInstant();
                    Instant blockedUntil = blockedUntilZoned.toInstant();
                    Instant windowClose = closesAt.atZone(zone).toInstant();
                    LocalTime blockedEnd = blockedUntilZoned.toLocalTime();
                    boolean closed = exceptions.stream()
                            .filter(exception -> "CLOSED".equals(exception.kind()))
                            .anyMatch(exception -> slotStart.toLocalTime().isBefore(exception.endsAt())
                                    && blockedEnd.isAfter(exception.startsAt()));
                    long overlaps = occupied.stream()
                            .filter(block -> block.overlaps(startsAt, blockedUntil, now)).count();
                    if (slotStart.equals(start.toLocalDateTime()) && !startsAt.isBefore(earliest)
                            && !blockedUntil.isAfter(windowClose) && !closed
                            && overlaps < resource.capacity() && seen.add(slotStart.toLocalTime())) {
                        Map<String, Object> slot = new LinkedHashMap<>();
                        slot.put("resourceId", resource.id().toString());
                        slot.put("resourceName", resource.name());
                        slot.put("date", date.toString());
                        slot.put("startTime", slotStart.toLocalTime().toString());
                        slot.put("endTime", end.toLocalTime().toString());
                        slot.put("startsAt", start.toOffsetDateTime().toString());
                        slot.put("endsAt", end.toOffsetDateTime().toString());
                        slot.put("priceMinor", schedule.priceMinor());
                        slot.put("currency", schedule.currency());
                        slot.put("timeZone", zone.getId());
                        result.add(slot);
                    }
                    cursor = cursor.plusMinutes(SLOT_INTERVAL_MINUTES);
                }
            }
        }
        return result;
    }

    private List<TimeWindow> loadWorkingWindows(UUID businessId, UUID resourceId, LocalDate date) {
        List<TimeWindow> specific = db.sql("""
                SELECT opens_at, closes_at FROM working_hours
                WHERE business_id = ? AND resource_id = ? AND weekday = ?
                ORDER BY opens_at
                """)
                .params(businessId, resourceId, date.getDayOfWeek().getValue())
                .query((rs, row) -> new TimeWindow(
                        rs.getTime("opens_at").toLocalTime(), rs.getTime("closes_at").toLocalTime()))
                .list();
        if (!specific.isEmpty()) {
            return new ArrayList<>(specific);
        }
        return db.sql("""
                SELECT opens_at, closes_at FROM working_hours
                WHERE business_id = ? AND resource_id IS NULL AND weekday = ?
                ORDER BY opens_at
                """)
                .params(businessId, date.getDayOfWeek().getValue())
                .query((rs, row) -> new TimeWindow(
                        rs.getTime("opens_at").toLocalTime(), rs.getTime("closes_at").toLocalTime()))
                .list();
    }

    private List<ExceptionWindow> loadExceptions(UUID businessId, UUID resourceId, LocalDate date) {
        return db.sql("""
                SELECT starts_at, ends_at, kind FROM schedule_exceptions
                WHERE business_id = ? AND local_date = ?
                  AND (resource_id IS NULL OR resource_id = ?)
                ORDER BY starts_at
                """)
                .params(businessId, date, resourceId)
                .query((rs, row) -> new ExceptionWindow(
                        rs.getTime("starts_at").toLocalTime(),
                        rs.getTime("ends_at").toLocalTime(),
                        rs.getString("kind")))
                .list();
    }
}
