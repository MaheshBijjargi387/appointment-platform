package com.mahesh.appointments.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class SessionController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final OtpRepository otps;
    private final HttpSessionSecurityContextRepository sessions = new HttpSessionSecurityContextRepository();

    record LoginRequest(@NotBlank String mobile, @NotBlank String password) {
    }

    record LoginCode(@NotNull UUID userId, @NotBlank String code) {
    }

    // Step 1: check the password and send an OTP
    @PostMapping("/login")
    @Transactional
    public Map<String, Object> login(@Valid @RequestBody LoginRequest request) {
        User user = users.findByMobile(request.mobile())
                .filter(u -> encoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Wrong mobile or password"));

        if (!"ACTIVE".equals(user.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verify your mobile first");
        }

        String code = String.format("%06d", new SecureRandom().nextInt(1_000_000));
        otps.deleteByUserId(user.getId());
        OtpChallenge otp = new OtpChallenge();
        otp.setUserId(user.getId());
        otp.setCodeHash(encoder.encode(code));
        otp.setExpiresAt(Instant.now().plusSeconds(300));
        otps.save(otp);

        log.info("DEV ONLY - login OTP for {} is {}", request.mobile(), code);
        return Map.of("userId", user.getId());
    }

    // Step 2: check the OTP and start the session
    @PostMapping("/login/verify")
    @Transactional(noRollbackFor = ResponseStatusException.class) // keeps the attempt count
    public Map<String, Object> verifyLogin(@Valid @RequestBody LoginCode request,
                                           HttpServletRequest http, HttpServletResponse response) {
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
        User user = users.findById(request.userId())
                .filter(u -> "ACTIVE".equals(u.getStatus()))
                .orElseThrow(() -> invalid);
        otps.delete(otp);

        List<SimpleGrantedAuthority> roles = user.isPlatformAdmin()
                ? List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
                : List.of();

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                user.getId().toString(), null, roles));
        http.getSession();
        http.changeSessionId(); // prevents session fixation
        sessions.saveContext(context, http, response);

        return Map.of("userId", user.getId());
    }

    @GetMapping("/me")
    public Map<String, Object> me(Authentication authentication) {
        User user = users.findById(UUID.fromString(authentication.getName())).orElseThrow();
        return Map.of("fullName", user.getFullName(), "mobile", user.getMobile());
    }
}