package com.trustauth.platform.user.service;

import com.trustauth.platform.user.dto.UserDto;
import com.trustauth.platform.user.entity.Role;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.entity.UserStatus;
import com.trustauth.platform.user.exception.UserAlreadyExistsException;
import com.trustauth.platform.user.exception.UserNotFoundException;
import com.trustauth.platform.event.service.AuthEventPublisher;
import com.trustauth.platform.user.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

// TrustAuth | Module: user | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_02_USER.md
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthEventPublisher eventPublisher;

    @Transactional
    public User createUser(String username, String email) {
        return createUserWithRole(username, email, Role.USER);
    }

    @Transactional
    public User createUserWithRole(String username, String email, Role role) {
        if (userRepository.existsByUsername(username)) {
            throw new UserAlreadyExistsException("Username '" + username + "' is already taken", "user/already-exists");
        }
        if (userRepository.existsByEmail(email)) {
            throw new UserAlreadyExistsException("Email '" + email + "' is already taken", "user/already-exists");
        }
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts(0);
        user.setRole(role);
        return userRepository.save(user);
    }

    public User getByUsername(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new UserNotFoundException("No user found with username '" + username + "'", "user/not-found"));
    }

    public Optional<User> findByUsernameOptional(String username) {
        return userRepository.findByUsername(username);
    }

    public User getById(UUID userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserNotFoundException("No user found with id '" + userId + "'", "user/not-found"));
    }

    /** Hashes and stores password for a user — used for admin/SUPER_ADMIN accounts only. */
    @Transactional
    public void setPassword(UUID userId, String rawPassword) {
        User user = getById(userId);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        userRepository.save(user);
    }

    /** Verifies a raw password against the stored BCrypt hash. */
    public boolean checkPassword(User user, String rawPassword) {
        return user.getPasswordHash() != null
                && passwordEncoder.matches(rawPassword, user.getPasswordHash());
    }

    /**
     * Seeds a SUPER_ADMIN user if none exists. Called once at startup.
     * Credentials: username=admin, password=admin (change in production!)
     */
    @Transactional
    public void seedSuperAdmin() {
        if (userRepository.findByUsername("admin").isEmpty()) {
            User admin = new User();
            admin.setUsername("admin");
            admin.setEmail("admin@trustauth.dev");
            admin.setStatus(UserStatus.ACTIVE);
            admin.setFailedAttempts(0);
            admin.setRole(Role.SUPER_ADMIN);
            admin.setPasswordHash(passwordEncoder.encode("admin"));
            userRepository.save(admin);
        }
    }

    @Transactional
    public void recordFailedAttempt(UUID userId, String ipAddress) {
        userRepository.incrementFailedAttempts(userId);
        User user = getById(userId);
        if (user.getFailedAttempts() >= 10) {
            lockUser(userId, OffsetDateTime.now().plusMinutes(30));
            eventPublisher.publishAccountLocked(userId.toString(), user.getFailedAttempts(), ipAddress);
        }
    }

    @Transactional
    public void resetFailedAttempts(UUID userId) {
        userRepository.resetLockState(userId);
    }

    @Transactional
    public void lockUser(UUID userId, OffsetDateTime lockedUntil) {
        userRepository.lockUser(userId, lockedUntil);
    }

    @Transactional
    public void unlockUser(UUID userId, String adminUsername) {
        userRepository.resetLockState(userId);
        eventPublisher.publishAccountUnlocked(userId.toString(), adminUsername);
    }

    public boolean isLocked(User user) {
        return user.getLockedUntil() != null && user.getLockedUntil().isAfter(OffsetDateTime.now());
    }

    public UserDto toDto(User user) {
        return UserDto.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .status(user.getStatus().name())
                .createdAt(user.getCreatedAt())
                .build();
    }
}
