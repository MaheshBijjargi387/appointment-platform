package com.mahesh.appointments.identity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserRepository users;
    private final OtpRepository otps;
    private final PasswordEncoder encoder;

    record RegisterRequest(
            @NotBlank @Size(max = 150) String fullName,
            @NotNull @Pattern(regexp = "[6-9]\\d{9}") String mobile,
            @NotNull @Size(min = 8, max = 64) String password,
            @NotNull String confirmPassword) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> register(@Valid @RequestBody RegisterRequest request) {
        if (!request.password().equals(request.confirmPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Passwords do not match");
        }
        if (users.existsByMobile(request.mobile())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mobile already registered");
        }

        User user = new User();
        user.setFullName(request.fullName());
        user.setMobile(request.mobile());
        user.setPasswordHash(encoder.encode(request.password()));
        users.save(user);

        String code = String.format("%06d", new SecureRandom().nextInt(1_000_000));
        OtpChallenge otp = new OtpChallenge();
        otp.setUserId(user.getId());
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(Instant.now().plusSeconds(300));
        otps.save(otp);

        log.info("DEV ONLY - OTP for {} is {}", request.mobile(), code);
        return Map.of("userId", user.getId());
    }
}