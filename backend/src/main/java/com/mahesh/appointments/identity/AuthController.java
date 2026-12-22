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

    record VerifyRequest(
            @NotNull UUID userId,
            @NotNull @Pattern(regexp = "\\d{6}") String code) {
    }

    record ResendRequest(@NotNull UUID userId) {
    }

    record LoginRequest(@NotBlank String mobile, @NotBlank String password) {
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

        String code = newCode();
        OtpChallenge otp = new OtpChallenge();
        otp.setUserId(user.getId());
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(Instant.now().plusSeconds(300));
        otps.save(otp);

        log.info("DEV ONLY - OTP for {} is {}", request.mobile(), code);
        return Map.of("userId", user.getId());
    }

    @PostMapping("/verify-otp")
    @Transactional(noRollbackFor = ResponseStatusException.class) // keeps the attempt count
    public Map<String, String> verifyOtp(@Valid @RequestBody VerifyRequest request) {
        ResponseStatusException invalid =
                new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or expired OTP");

        OtpChallenge otp = otps.findByUserId(request.userId()).orElseThrow(() -> invalid);

        if (otp.getExpiresAt().isBefore(Instant.now()) || otp.getAttempts() >= 5) {
            throw invalid;
        }
        if (!encoder.matches(request.code(), otp.getCodeHash())) {
            otp.setAttempts(otp.getAttempts() + 1);
            throw invalid;
        }

        users.findById(request.userId()).orElseThrow(() -> invalid).setStatus("ACTIVE");
        otps.delete(otp);
        return Map.of("status", "ACTIVE");
    }

    @PostMapping("/resend-otp")
    @Transactional
    public Map<String, String> resendOtp(@Valid @RequestBody ResendRequest request) {
        OtpChallenge otp = otps.findByUserId(request.userId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nothing to resend"));

        Instant now = Instant.now();
        boolean expired = otp.getExpiresAt().isBefore(now);
        boolean tooSoon = otp.getExpiresAt().isAfter(now.plusSeconds(240)); // sent under 60s ago

        if (tooSoon || (!expired && otp.getAttempts() >= 5)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Please wait");
        }

        String code = newCode();
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(now.plusSeconds(300));
        if (expired) {
            otp.setAttempts(0);
        }

        log.info("DEV ONLY - new OTP for user {} is {}", request.userId(), code);
        return Map.of("status", "OTP_SENT");
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest request) {
        User user = users.findByMobile(request.mobile())
                .filter(u -> encoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Wrong mobile or password"));

        if (!"ACTIVE".equals(user.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verify your mobile first");
        }
        return Map.of("userId", user.getId());
    }

    private String newCode() {
        return String.format("%06d", new SecureRandom().nextInt(1_000_000));
    }
}