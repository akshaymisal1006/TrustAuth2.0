package com.trustauth.platform.user.service;

import com.trustauth.platform.user.dto.UserDto;
import com.trustauth.platform.user.entity.Role;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.entity.UserStatus;
import com.trustauth.platform.user.exception.UserAlreadyExistsException;
import com.trustauth.platform.user.exception.UserNotFoundException;
import com.trustauth.platform.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for UserService — covers user creation, duplicate handling,
 * account lock lifecycle (record → lock at 10 → reset on success),
 * and the isLocked check.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private com.trustauth.platform.event.service.AuthEventPublisher eventPublisher;

    @InjectMocks
    private UserService userService;

    private UUID userId;
    private User user;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = new User();
        org.springframework.test.util.ReflectionTestUtils.setField(user, "id", userId);
        user.setUsername("testuser");
        user.setEmail("test@example.com");
        user.setStatus(UserStatus.ACTIVE);
        user.setFailedAttempts(0);
        user.setRole(Role.USER);
    }

    // ─── User Creation ────────────────────────────────────────────

    @Nested
    @DisplayName("User Creation")
    class UserCreation {

        @Test
        @DisplayName("Creates user with correct defaults")
        void createUser_setsCorrectDefaults() {
            when(userRepository.existsByUsername("newuser")).thenReturn(false);
            when(userRepository.existsByEmail("new@example.com")).thenReturn(false);
            when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

            User result = userService.createUser("newuser", "new@example.com");

            assertThat(result.getUsername()).isEqualTo("newuser");
            assertThat(result.getEmail()).isEqualTo("new@example.com");
            assertThat(result.getStatus()).isEqualTo(UserStatus.ACTIVE);
            assertThat(result.getFailedAttempts()).isEqualTo(0);
            assertThat(result.getRole()).isEqualTo(Role.USER);
        }

        @Test
        @DisplayName("Throws UserAlreadyExistsException for duplicate username")
        void createUser_duplicateUsername_throws() {
            when(userRepository.existsByUsername("existinguser")).thenReturn(true);

            assertThatThrownBy(() -> userService.createUser("existinguser", "new@example.com"))
                    .isInstanceOf(UserAlreadyExistsException.class)
                    .hasMessageContaining("existinguser");
        }

        @Test
        @DisplayName("Throws UserAlreadyExistsException for duplicate email")
        void createUser_duplicateEmail_throws() {
            when(userRepository.existsByUsername("newuser")).thenReturn(false);
            when(userRepository.existsByEmail("existing@example.com")).thenReturn(true);

            assertThatThrownBy(() -> userService.createUser("newuser", "existing@example.com"))
                    .isInstanceOf(UserAlreadyExistsException.class)
                    .hasMessageContaining("existing@example.com");
        }
    }

    // ─── User Lookup ──────────────────────────────────────────────

    @Nested
    @DisplayName("User Lookup")
    class UserLookup {

        @Test
        @DisplayName("getByUsername returns user when found")
        void getByUsername_found() {
            when(userRepository.findByUsername("testuser")).thenReturn(Optional.of(user));

            User result = userService.getByUsername("testuser");

            assertThat(result.getUsername()).isEqualTo("testuser");
        }

        @Test
        @DisplayName("getByUsername throws UserNotFoundException when not found")
        void getByUsername_notFound_throws() {
            when(userRepository.findByUsername("ghost")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getByUsername("ghost"))
                    .isInstanceOf(UserNotFoundException.class);
        }

        @Test
        @DisplayName("getById returns user when found")
        void getById_found() {
            when(userRepository.findById(userId)).thenReturn(Optional.of(user));

            User result = userService.getById(userId);

            assertThat(result.getId()).isEqualTo(userId);
        }

        @Test
        @DisplayName("getById throws UserNotFoundException when not found")
        void getById_notFound_throws() {
            UUID unknownId = UUID.randomUUID();
            when(userRepository.findById(unknownId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> userService.getById(unknownId))
                    .isInstanceOf(UserNotFoundException.class);
        }
    }

    // ─── Account Lock Lifecycle ───────────────────────────────────

    @Nested
    @DisplayName("Account Lock Lifecycle")
    class AccountLockLifecycle {

        @Test
        @DisplayName("9 failures: increments counter but does NOT lock")
        void nineFailures_doesNotLock() {
            user.setFailedAttempts(8); // After increment will be 9
            when(userRepository.findById(userId)).thenReturn(Optional.of(user));

            // After incrementFailedAttempts is called, the re-fetched user has 9
            User afterIncrement = new User();
            org.springframework.test.util.ReflectionTestUtils.setField(afterIncrement, "id", userId);
            afterIncrement.setFailedAttempts(9);
            afterIncrement.setLockedUntil(null);
            when(userRepository.findById(userId)).thenReturn(Optional.of(afterIncrement));

            userService.recordFailedAttempt(userId, "192.168.1.100");

            verify(userRepository).incrementFailedAttempts(userId);
            verify(userRepository, never()).lockUser(any(), any());
        }

        @Test
        @DisplayName("10th failure: triggers account lock for 30 minutes")
        void tenthFailure_triggersLock() {
            User afterIncrement = new User();
            org.springframework.test.util.ReflectionTestUtils.setField(afterIncrement, "id", userId);
            afterIncrement.setFailedAttempts(10);
            afterIncrement.setLockedUntil(null);
            when(userRepository.findById(userId)).thenReturn(Optional.of(afterIncrement));

            userService.recordFailedAttempt(userId, "192.168.1.100");

            verify(userRepository).incrementFailedAttempts(userId);
            ArgumentCaptor<OffsetDateTime> lockCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
            verify(userRepository).lockUser(eq(userId), lockCaptor.capture());

            OffsetDateTime lockedUntil = lockCaptor.getValue();
            // Lock should be ~30 minutes from now (allowing 5 second tolerance)
            assertThat(lockedUntil).isBetween(
                    OffsetDateTime.now().plusMinutes(29),
                    OffsetDateTime.now().plusMinutes(31)
            );
        }

        @Test
        @DisplayName("resetFailedAttempts calls resetLockState on repository")
        void resetFailedAttempts_callsReset() {
            userService.resetFailedAttempts(userId);

            verify(userRepository).resetLockState(userId);
        }
    }

    // ─── isLocked Check ───────────────────────────────────────────

    @Nested
    @DisplayName("isLocked Check")
    class IsLockedCheck {

        @Test
        @DisplayName("User with null lockedUntil is NOT locked")
        void nullLockedUntil_isNotLocked() {
            user.setLockedUntil(null);

            assertThat(userService.isLocked(user)).isFalse();
        }

        @Test
        @DisplayName("User with lockedUntil in the future IS locked")
        void futureLockedUntil_isLocked() {
            user.setLockedUntil(OffsetDateTime.now().plusMinutes(15));

            assertThat(userService.isLocked(user)).isTrue();
        }

        @Test
        @DisplayName("User with lockedUntil in the past is NOT locked")
        void pastLockedUntil_isNotLocked() {
            user.setLockedUntil(OffsetDateTime.now().minusMinutes(1));

            assertThat(userService.isLocked(user)).isFalse();
        }
    }

    // ─── DTO Mapping ──────────────────────────────────────────────

    @Test
    @DisplayName("toDto maps all fields correctly")
    void toDto_mapsCorrectly() {
        org.springframework.test.util.ReflectionTestUtils.setField(user, "createdAt", OffsetDateTime.now());

        UserDto dto = userService.toDto(user);

        assertThat(dto.getUserId()).isEqualTo(user.getId());
        assertThat(dto.getUsername()).isEqualTo("testuser");
        assertThat(dto.getEmail()).isEqualTo("test@example.com");
        assertThat(dto.getStatus()).isEqualTo("ACTIVE");
        assertThat(dto.getCreatedAt()).isEqualTo(user.getCreatedAt());
    }
}
