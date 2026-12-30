package com.mahesh.appointments.business;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mahesh.appointments.common.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class ServiceAvailabilityTests {

    @Autowired
    private JdbcClient db;

    @Autowired
    private TenantContext tenant;

    @Autowired
    private ServiceController services;

    @Autowired
    private BusinessController businesses;

    @Autowired
    private AvailabilityController availability;

    @Autowired
    private AppointmentController appointments;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void ownerCanConfigureServicesAndAvailabilityForTheirPublishedBusiness() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            UUID ownerId = UUID.randomUUID();
            UUID categoryId = db.sql("SELECT id FROM categories ORDER BY name LIMIT 1")
                    .query(UUID.class).single();
            String mobile = "6" + String.format("%09d", Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000));
            db.sql("""
                    INSERT INTO users (id, full_name, mobile, password_hash, status)
                    VALUES (?, 'Service test', ?, 'test-hash', 'ACTIVE')
                    """)
                    .params(ownerId, mobile).update();
            tenant.setUser(ownerId);

            String slug = "service-test-" + UUID.randomUUID();
            UUID businessId = db.sql("""
                    INSERT INTO businesses
                        (owner_id, category_id, name, slug, phone, address, city, status)
                    VALUES (?, ?, 'Service test business', ?, '6000000000', 'Test address',
                            'Test city', 'PUBLISHED')
                    RETURNING id
                    """)
                    .params(ownerId, categoryId, slug)
                    .query(UUID.class).single();
            tenant.setBusiness(businessId);

            Authentication auth = UsernamePasswordAuthenticationToken.authenticated(
                    ownerId.toString(), null, List.of());
            businesses.updateOwnedBusiness(businessId,
                    new BusinessController.BusinessUpdate(
                            "Updated service business", "Updated description", "6000000000",
                            "Updated address", "Updated city",
                            new BusinessController.Details(
                                    "Provider", "Updated short description", null, null, 5,
                                    "English", "India", "Karnataka", "Area", "560001", null,
                                    true, false)),
                    auth);
            assertEquals("Updated service business", businesses.ownedBusiness(businessId, auth).get("name"));
            assertEquals(1, businesses.directory("Updated", "", "Updated city").size());
            services.create(businessId,
                    new ServiceController.ServiceRequest(
                            "Consultation", "General consultation", 30, 5, 2500,
                            ServiceController.DeliveryMode.AT_BUSINESS,
                            ServiceController.ConfirmationMode.MANUAL),
                    auth);

            Map<String, Object> saveHours = availability.saveWorkingHours(businessId,
                    new AvailabilityController.WorkingHoursRequest(List.of(
                            new AvailabilityController.WorkingHour(1, LocalTime.of(9, 0), LocalTime.NOON),
                            new AvailabilityController.WorkingHour(1, LocalTime.of(13, 0), LocalTime.of(17, 0)))),
                    auth);

            assertEquals(2, saveHours.get("saved"));
            assertEquals(1, services.list(businessId, auth).size());
            assertEquals(1, services.publicServices(slug).size());
            assertEquals(2, availability.workingHours(businessId, auth).size());

            LocalDate exceptionDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2);
            availability.addException(businessId,
                    new AvailabilityController.ExceptionRequest(
                            null, exceptionDate, LocalTime.of(9, 0), LocalTime.NOON,
                            AvailabilityController.ExceptionKind.CLOSED, "Holiday"),
                    auth);
            assertEquals(1, availability.exceptions(businessId, auth).size());
            assertEquals(720, availability.policy(businessId, auth).get("hold_minutes"));
            status.setRollbackOnly();
        });
    }

    @Test
    void publicSlotsRespectHoursAndBookingCreatesAnExclusivePendingHold() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            UUID ownerId = UUID.randomUUID();
            UUID customerId = UUID.randomUUID();
            UUID categoryId = db.sql("SELECT id FROM categories ORDER BY name LIMIT 1")
                    .query(UUID.class).single();
            String ownerMobile = "6" + String.format("%09d", Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000));
            String customerMobile = "7" + String.format("%09d", Math.floorMod(UUID.randomUUID().hashCode(), 1_000_000_000));
            db.sql("""
                    INSERT INTO users (id, full_name, mobile, password_hash, status)
                    VALUES (?, 'Appointment owner', ?, 'test-hash', 'ACTIVE'),
                           (?, 'Appointment customer', ?, 'test-hash', 'ACTIVE')
                    """)
                    .params(ownerId, ownerMobile, customerId, customerMobile).update();
            tenant.setUser(ownerId);

            String slug = "appointment-test-" + UUID.randomUUID();
            UUID businessId = db.sql("""
                    INSERT INTO businesses
                        (owner_id, category_id, name, slug, phone, address, city, status)
                    VALUES (?, ?, 'Appointment test business', ?, '6000000000', 'Test address',
                            'Test city', 'PUBLISHED')
                    RETURNING id
                    """)
                    .params(ownerId, categoryId, slug).query(UUID.class).single();
            tenant.setBusiness(businessId);

            Authentication ownerAuth = UsernamePasswordAuthenticationToken.authenticated(
                    ownerId.toString(), null, List.of());
            Authentication customerAuth = UsernamePasswordAuthenticationToken.authenticated(
                    customerId.toString(), null, List.of());
            Map<String, Object> service = services.create(businessId,
                    new ServiceController.ServiceRequest(
                            "Appointment consultation", null, 30, 5, 2500,
                            ServiceController.DeliveryMode.AT_BUSINESS,
                            ServiceController.ConfirmationMode.MANUAL),
                    ownerAuth);
            UUID serviceId = (UUID) service.get("id");

            LocalDate date = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2);
            availability.saveWorkingHours(businessId,
                    new AvailabilityController.WorkingHoursRequest(List.of(
                            new AvailabilityController.WorkingHour(
                                    date.getDayOfWeek().getValue(),
                                    LocalTime.of(10, 0), LocalTime.NOON))),
                    ownerAuth);

            List<Map<String, Object>> slots = appointments.slots(slug, serviceId, date);
            assertTrue(slots.stream().anyMatch(slot -> slot.get("startTime").equals("10:00")));
            Map<String, Object> firstSlot = slots.stream()
                    .filter(slot -> slot.get("startTime").equals("10:00"))
                    .findFirst().orElseThrow();
            UUID resourceId = UUID.fromString((String) firstSlot.get("resourceId"));

            Map<String, Object> booking = appointments.book(slug,
                    new AppointmentController.BookingRequest(
                            serviceId, resourceId, date, LocalTime.of(10, 0)),
                    customerAuth);

            assertEquals("PENDING", booking.get("status"));
            assertTrue(booking.get("holdExpiresAt") instanceof String);
            List<Map<String, Object>> remainingSlots = appointments.slots(slug, serviceId, date);
            assertFalse(remainingSlots.stream().anyMatch(slot ->
                    slot.get("resourceId").equals(resourceId.toString())
                            && slot.get("startTime").equals("10:00")));
            ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                    () -> appointments.book(slug,
                            new AppointmentController.BookingRequest(
                                    serviceId, resourceId, date, LocalTime.of(10, 0)),
                            customerAuth));
            assertEquals(409, conflict.getStatusCode().value());
            assertEquals(1, appointments.mine(customerAuth).size());
            Map<String, Object> customerAppointment = appointments.mine(customerAuth).getFirst();
            assertEquals(1, appointments.forBusiness(businessId, ownerAuth).size());
            assertEquals("CONFIRMED", appointments.updateStatus(
                    businessId, (UUID) customerAppointment.get("id"),
                    new AppointmentController.StatusRequest(AppointmentController.AppointmentStatus.CONFIRMED),
                    ownerAuth).get("status"));
            assertEquals("CANCELLED", appointments.cancelMine(
                    (UUID) customerAppointment.get("id"), customerAuth).get("status"));
            status.setRollbackOnly();
        });
    }
}
