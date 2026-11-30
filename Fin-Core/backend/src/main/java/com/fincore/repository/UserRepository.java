package com.fincore.repository;

import com.fincore.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;
import com.fincore.domain.Role;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByUsername(String username);
    Optional<User> findByEmail(String email);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    List<User> findByRole(Role role);
}
