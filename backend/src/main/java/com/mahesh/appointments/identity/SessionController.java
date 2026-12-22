package com.mahesh.appointments.identity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/auth")
@RequiredArgsConstructor
public class SessionController {

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final HttpSessionSecurityContextRepository sessions = new HttpSessionSecurityContextRepository();

    record LoginRequest(@NotBlank String mobile, @NotBlank String password) {
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest request,
                                     HttpServletRequest http, HttpServletResponse response) {
        User user = users.findByMobile(request.mobile())
                .filter(u -> encoder.matches(request.password(), u.getPasswordHash()))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.UNAUTHORIZED, "Wrong mobile or password"));

        if (!"ACTIVE".equals(user.getStatus())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verify your mobile first");
        }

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