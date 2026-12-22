package com.mahesh.appointments.identity;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity @Table(name = "users")
@Getter @Setter
public class User {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String fullName;
    private String mobile;
    private String passwordHash;
    private String status = "PENDING_VERIFICATION";
    private boolean platformAdmin;
}