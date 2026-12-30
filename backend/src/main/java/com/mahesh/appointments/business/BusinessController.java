package com.mahesh.appointments.business;

import com.mahesh.appointments.common.TenantContext;
import com.mahesh.appointments.forms.FormSubmissionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequiredArgsConstructor
public class BusinessController {

    private final JdbcClient db;
    private final FormSubmissionService submissions;
    private final TenantContext tenant;

    record BusinessRequest(
            @NotNull UUID categoryId,
            @NotBlank @Size(max = 150) String name,
            @Size(max = 2000) String description,
            @NotNull @Pattern(regexp = "[6-9]\\d{9}") String phone,
            @NotBlank @Size(max = 300) String address,
            @NotBlank @Size(max = 100) String city,
            @NotNull Map<String, Object> answers,
            @NotNull @Valid Details details) {
    }

    record Details(
            @Size(max = 100) String designation,
            @Size(max = 200) String shortDescription,
            @Size(max = 255) @Pattern(regexp = "https?://.+") String website,
            @Email @Size(max = 255) String businessEmail,
            @Min(0) @Max(80) Integer experienceYears,
            @Size(max = 200) String languages,
            @NotBlank @Size(max = 60) String country,
            @NotBlank @Size(max = 100) String state,
            @Size(max = 100) String area,
            @NotNull @Pattern(regexp = "[1-9]\\d{5}") String pinCode,
            @Size(max = 500) @Pattern(regexp = "https://.+") String mapsLink,
            boolean onlineService,
            boolean homeVisit) {
    }

    record BusinessUpdate(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 2000) String description,
            @NotNull @Pattern(regexp = "[6-9]\\d{9}") String phone,
            @NotBlank @Size(max = 300) String address,
            @NotBlank @Size(max = 100) String city,
            @NotNull @Valid Details details) {
    }

    @PostMapping("/v1/businesses")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@Valid @RequestBody BusinessRequest request, Authentication auth) {
        UUID ownerId = UUID.fromString(auth.getName());
        tenant.setUser(ownerId);
        boolean requiresVerification = db.sql(
                        "SELECT requires_verification FROM categories WHERE id = ? AND active")
                .param(request.categoryId()).query(Boolean.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown category"));

        String slug = request.name().toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "")
                + "-" + UUID.randomUUID().toString().substring(0, 6);
        String status = requiresVerification ? "PENDING_VERIFICATION" : "PUBLISHED";

        UUID id = db.sql("""
                INSERT INTO businesses (owner_id, category_id, name, slug, description,
                                        phone, address, city, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""")
                .params(ownerId, request.categoryId(), request.name().trim(), slug,
                        request.description(), request.phone(), request.address(), request.city(), status)
                .query(UUID.class).single();
        tenant.setBusiness(id);

        Details d = request.details();
        db.sql("""
                UPDATE businesses SET designation = ?, short_description = ?, website = ?,
                    business_email = ?, experience_years = ?, languages = ?, country = ?, state = ?,
                    area = ?, pin_code = ?, maps_link = ?, online_service = ?, home_visit = ?
                WHERE id = ?""")
                .params(d.designation(), d.shortDescription(), d.website(), d.businessEmail(),
                        d.experienceYears(), d.languages(), d.country(), d.state(), d.area(), d.pinCode(),
                        d.mapsLink(), d.onlineService(), d.homeVisit(), id)
                .update();

        submissions.saveRegistration(id, request.categoryId(), request.answers());
        return Map.of("id", id, "slug", slug, "status", status);
    }

    // Only the signed-in owner's businesses
    @GetMapping("/v1/businesses/mine")
    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine(Authentication auth) {
        tenant.setUser(UUID.fromString(auth.getName()));
        return db.sql("SELECT id, name, slug, status FROM businesses WHERE owner_id = ? ORDER BY created_at")
                .param(UUID.fromString(auth.getName())).query().listOfRows();
    }

    @GetMapping("/v1/businesses/{businessId}")
    @Transactional(readOnly = true)
    public Map<String, Object> ownedBusiness(@PathVariable UUID businessId, Authentication auth) {
        tenant.requireOwner(businessId, UUID.fromString(auth.getName()));
        return db.sql("""
                SELECT id, name, description, phone, address, city, designation, short_description,
                       website, business_email, experience_years, languages, country, state, area,
                       pin_code, maps_link, online_service, home_visit
                FROM businesses WHERE id = ?
                """)
                .param(businessId).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Business not found"));
    }

    @PutMapping("/v1/businesses/{businessId}")
    @Transactional
    public Map<String, String> updateOwnedBusiness(
            @PathVariable UUID businessId,
            @Valid @RequestBody BusinessUpdate request,
            Authentication auth) {
        tenant.requireOwner(businessId, UUID.fromString(auth.getName()));
        Details d = request.details();
        db.sql("""
                UPDATE businesses SET name = ?, description = ?, phone = ?, address = ?, city = ?,
                    designation = ?, short_description = ?, website = ?, business_email = ?,
                    experience_years = ?, languages = ?, country = ?, state = ?, area = ?,
                    pin_code = ?, maps_link = ?, online_service = ?, home_visit = ?, updated_at = now()
                WHERE id = ?
                """)
                .params(request.name().trim(), request.description(), request.phone(), request.address(),
                        request.city().trim(), d.designation(), d.shortDescription(), d.website(),
                        d.businessEmail(), d.experienceYears(), d.languages(), d.country(), d.state(),
                        d.area(), d.pinCode(), d.mapsLink(), d.onlineService(), d.homeVisit(), businessId)
                .update();
        return Map.of("status", "SAVED");
    }

    @GetMapping("/v1/public/businesses/{slug}")
    public Map<String, Object> profile(@PathVariable String slug) {
        return db.sql("""
                SELECT b.category_id, b.name, b.designation, b.short_description, b.description, b.website,
                       b.business_email, b.experience_years, b.languages, b.phone, b.address, b.area,
                       b.city, b.state, b.country, b.pin_code, b.maps_link, b.online_service,
                       b.home_visit, c.name AS category
                FROM businesses b JOIN categories c ON c.id = b.category_id
                WHERE b.slug = ? AND b.status = 'PUBLISHED'""")
                .param(slug).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/v1/public/businesses")
    public List<Map<String, Object>> directory(
            @RequestParam(defaultValue = "") String query,
            @RequestParam(defaultValue = "") String category,
            @RequestParam(defaultValue = "") String city) {
        String search = "%" + query.trim() + "%";
        String categorySearch = "%" + category.trim() + "%";
        String citySearch = "%" + city.trim() + "%";
        return db.sql("""
                SELECT b.name, b.slug, b.short_description, b.address, b.area, b.city,
                       b.state, b.country, c.name AS category
                FROM businesses b
                JOIN categories c ON c.id = b.category_id
                WHERE b.status = 'PUBLISHED'
                  AND (b.name ILIKE ? OR COALESCE(b.short_description, '') ILIKE ?
                       OR EXISTS (
                           SELECT 1 FROM services s
                           WHERE s.business_id = b.id AND s.active AND s.name ILIKE ?
                       ))
                  AND c.name ILIKE ?
                  AND b.city ILIKE ?
                ORDER BY b.name, b.id
                LIMIT 100
                """)
                .params(search, search, search, categorySearch, citySearch)
                .query().listOfRows();
    }

    @PutMapping("/v1/admin/businesses/{id}/approve")
    @Transactional
    public Map<String, String> approve(@PathVariable UUID id) {
        tenant.setAdmin();
        int updated = db.sql("UPDATE businesses SET status = 'PUBLISHED' WHERE id = ?").param(id).update();
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return Map.of("status", "PUBLISHED");
    }
}