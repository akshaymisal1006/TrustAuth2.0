package com.trustauth.platform.common.handler;

import com.trustauth.platform.common.dto.ProblemDetail;
import com.trustauth.platform.common.exception.TrustAuthException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for GlobalExceptionHandler — validates RFC 7807 ProblemDetail format
 * and correlationId propagation for different exception types.
 */
@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    @InjectMocks
    private GlobalExceptionHandler exceptionHandler;

    private String correlationId;

    @BeforeEach
    void setUp() {
        correlationId = UUID.randomUUID().toString();
        MDC.put("correlationId", correlationId);
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    @DisplayName("TrustAuthException returns properly mapped ProblemDetail")
    void handleTrustAuthException_mapsCorrectly() {
        TrustAuthException ex = new TrustAuthException("Custom error message", 409, "custom/conflict") {};

        ResponseEntity<ProblemDetail> response = exceptionHandler.handleTrustAuthException(ex);

        assertThat(response.getStatusCodeValue()).isEqualTo(409);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getDetail()).isEqualTo("Custom error message");
        assertThat(problem.getType()).isEqualTo("https://trustauth.dev/errors/custom/conflict");
        assertThat(problem.getCorrelationId()).isEqualTo(correlationId);
        // Ensure anonymous subclass names are stripped properly or handled
        assertThat(problem.getTitle()).isNotNull();
    }

    @Test
    @DisplayName("Validation exception maps first field error to ProblemDetail")
    void handleValidationException_mapsFieldError() {
        MethodArgumentNotValidException ex = mock(MethodArgumentNotValidException.class);
        BindingResult bindingResult = mock(BindingResult.class);
        
        FieldError fieldError = new FieldError("objectName", "email", "must be a well-formed email address");
        when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError));
        when(ex.getBindingResult()).thenReturn(bindingResult);

        ResponseEntity<ProblemDetail> response = exceptionHandler.handleValidationException(ex);

        assertThat(response.getStatusCodeValue()).isEqualTo(400);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).isEqualTo("email: must be a well-formed email address");
        assertThat(problem.getType()).isEqualTo("https://trustauth.dev/errors/validation/invalid-input");
        assertThat(problem.getTitle()).isEqualTo("Validation Failed");
        assertThat(problem.getCorrelationId()).isEqualTo(correlationId);
    }

    @Test
    @DisplayName("AccessDeniedException returns 403 ProblemDetail")
    void handleAccessDenied_returns403() {
        AccessDeniedException ex = new AccessDeniedException("Access Denied");

        ResponseEntity<ProblemDetail> response = exceptionHandler.handleAccessDenied(ex);

        assertThat(response.getStatusCodeValue()).isEqualTo(403);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getStatus()).isEqualTo(403);
        assertThat(problem.getType()).isEqualTo("https://trustauth.dev/errors/auth/access-denied");
        assertThat(problem.getCorrelationId()).isEqualTo(correlationId);
    }

    @Test
    @DisplayName("Generic Exception returns 500 ProblemDetail")
    void handleGenericException_returns500() {
        Exception ex = new RuntimeException("Something blew up");

        ResponseEntity<ProblemDetail> response = exceptionHandler.handleGeneric(ex);

        assertThat(response.getStatusCodeValue()).isEqualTo(500);
        ProblemDetail problem = response.getBody();
        assertThat(problem).isNotNull();
        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getType()).isEqualTo("https://trustauth.dev/errors/internal/server-error");
        assertThat(problem.getCorrelationId()).isEqualTo(correlationId);
    }
}
