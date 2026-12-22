package com.mahesh.appointments.identity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "otp_challenges")
@Getter @Setter
public class OtpChallenge {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID userId;
    private String codeHash;
    private Instant expiresAt;
    private int attempts;
}