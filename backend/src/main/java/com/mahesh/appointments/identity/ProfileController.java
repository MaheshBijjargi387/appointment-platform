package com.mahesh.appointments.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/v1/me/profile")
@RequiredArgsConstructor
public class ProfileController {

    private final JdbcClient db;

    record ProfileRequest(
            @NotNull @Pattern(regexp = "Mr\\.|Ms\\.|Mrs\\.|Dr\\.|Prof\\.") String title,
            @NotBlank @Size(max = 60) String firstName,
            @Size(max = 60) String middleName,
            @NotBlank @Size(max = 60) String lastName,
            @NotBlank @Email @Size(max = 255) String email,
            @Past LocalDate dateOfBirth,
            @Pattern(regexp = "Female|Male|Other") String gender) {
    }

    // Always the signed-in user's own profile; no user id comes from the browser
    @GetMapping
    public Map<String, Object> read(Authentication auth) {
        return db.sql("""
                SELECT title, first_name AS "firstName", middle_name AS "middleName",
                       last_name AS "lastName", email
                FROM user_profiles WHERE user_id = ?""")
                .param(UUID.fromString(auth.getName()))
                .query().listOfRows().stream().findFirst().orElse(Map.of());
    }

    @PutMapping
    public Map<String, String> save(@Valid @RequestBody ProfileRequest p, Authentication auth) {
        db.sql("""
                INSERT INTO user_profiles (user_id, title, first_name, middle_name, last_name,
                                           email, date_of_birth, gender)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE SET
                    title = EXCLUDED.title, first_name = EXCLUDED.first_name,
                    middle_name = EXCLUDED.middle_name, last_name = EXCLUDED.last_name,
                    email = EXCLUDED.email, date_of_birth = EXCLUDED.date_of_birth,
                    gender = EXCLUDED.gender, updated_at = now()""")
                .params(UUID.fromString(auth.getName()), p.title(), p.firstName().trim(), p.middleName(),
                        p.lastName().trim(), p.email().trim(), p.dateOfBirth(), p.gender())
                .update();
        return Map.of("status", "SAVED");
    }
}