package com.mahesh.appointments.identity;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OtpRepository extends JpaRepository<OtpChallenge, UUID> {
}