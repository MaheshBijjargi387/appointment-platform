package com.mahesh.appointments.catalog;

import jakarta.persistence.*;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity @Table(name = "categories")
@Getter @Setter
public class Category {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private UUID parentId;
    private String name;
    private String slug;
    private String icon;
    private boolean active = true;
    private boolean requiresVerification;
}