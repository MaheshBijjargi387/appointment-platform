package com.mahesh.appointments.identity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "users")
@Getter @Setter
public class User {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String fullName;
    private String mobile;
    private String passwordHash;
    private String status = "PENDING_VERIFICATION";
}