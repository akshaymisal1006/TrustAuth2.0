package com.trustauth.platform.user.controller;

import com.trustauth.platform.user.dto.RegisterRequest;
import com.trustauth.platform.user.dto.RegisterResponse;
import com.trustauth.platform.user.dto.UserDto;
import com.trustauth.platform.user.entity.User;
import com.trustauth.platform.user.entity.UserStatus;
import com.trustauth.platform.user.repository.UserRepository;
import com.trustauth.platform.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

// TrustAuth | Module: user | Day: 1 (extended admin endpoints)
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users", description = "User management and registration")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserRepository userRepository;

    /** Register a new end-user (tenant user). */
    @PostMapping("/register")
    @Operation(summary = "Register a new user",
               description = "Creates a user account. FIDO2 credential registration is a separate step.")
    @ApiResponse(responseCode = "201", description = "User registered successfully")
    @ApiResponse(responseCode = "409", description = "Username or email already exists")
    @ApiResponse(responseCode = "400", description = "Validation failed")
    public ResponseEntity<RegisterResponse> register(@RequestBody @Valid RegisterRequest request) {
        User user = userService.createUser(request.getUsername(), request.getEmail());
        RegisterResponse response = RegisterResponse.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .status(user.getStatus().name())
                .createdAt(user.getCreatedAt())
                .build();
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    /** Admin: list all users, optionally filtered by tenantId and/or status. */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    @Operation(summary = "List all users (admin)")
    public ResponseEntity<List<UserDto>> listUsers(
            @RequestParam(required = false) String tenantId,
            @RequestParam(required = false) String status) {
        List<User> users = userRepository.findAll();
        List<UserDto> result = users.stream()
                .filter(u -> tenantId == null || tenantId.isBlank())
                .filter(u -> status == null || status.isBlank() || u.getStatus().name().equalsIgnoreCase(status))
                .map(userService::toDto)
                .collect(Collectors.toList());
        return ResponseEntity.ok(result);
    }

    /** Admin: unlock a user account. */
    @PostMapping("/{userId}/unlock")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    @Operation(summary = "Unlock a user account")
    public ResponseEntity<Void> unlockUser(@PathVariable UUID userId,
                                            @AuthenticationPrincipal UUID adminId) {
        User admin = userService.getById(adminId);
        userService.unlockUser(userId, admin.getUsername());
        return ResponseEntity.ok().build();
    }

    /** Admin: lock a user account indefinitely (or for 30 days). */
    @PostMapping("/{userId}/lock")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    @Operation(summary = "Lock a user account")
    public ResponseEntity<Void> lockUser(@PathVariable UUID userId) {
        userService.lockUser(userId, OffsetDateTime.now().plusDays(30));
        return ResponseEntity.ok().build();
    }

    /** Admin: delete a user. */
    @DeleteMapping("/{userId}")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN')")
    @Operation(summary = "Delete a user account")
    public ResponseEntity<Void> deleteUser(@PathVariable UUID userId) {
        userRepository.deleteById(userId);
        return ResponseEntity.noContent().build();
    }
}
