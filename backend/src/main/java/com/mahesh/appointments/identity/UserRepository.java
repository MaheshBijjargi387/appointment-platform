package com.mahesh.appointments.identity;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {
    boolean existsByMobile(String mobile);
    Optional<User> findByMobile(String mobile);
}