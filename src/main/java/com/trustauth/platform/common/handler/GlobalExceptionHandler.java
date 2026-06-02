package com.trustauth.platform.common.handler;

import com.trustauth.platform.common.dto.ProblemDetail;
import com.trustauth.platform.common.exception.TrustAuthException;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

// TrustAuth | Module: common | Day: 1
// Tool: Kimi K2.6 | Spec: TECH_SPEC_01_COMMON.md
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final String ERROR_BASE_URL = "https://trustauth.dev/errors/";

    @ExceptionHandler(TrustAuthException.class)
    public ResponseEntity<ProblemDetail> handleTrustAuthException(TrustAuthException ex) {
        String correlationId = MDC.get("correlationId");
        log.warn("Security event [type={}, status={}, correlationId={}, message={}]",
                ex.getTypeUrl(), ex.getHttpStatus(), correlationId, ex.getMessage());
        ProblemDetail problem = ProblemDetail.of(
                ex.getTypeUrl(),
                ex.getClass().getSimpleName().replace("Exception", ""),
                ex.getHttpStatus(),
                ex.getMessage(),
                correlationId
        );
        return ResponseEntity.status(ex.getHttpStatus()).body(problem);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ProblemDetail> handleValidationException(MethodArgumentNotValidException ex) {
        String correlationId = MDC.get("correlationId");
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .orElse("Validation failed");

        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + "validation/invalid-input",
                "Validation Failed",
                400,
                detail,
                correlationId
        );
        return ResponseEntity.status(400).body(problem);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException ex) {
        String correlationId = MDC.get("correlationId");
        log.warn("Access denied [correlationId={}]", correlationId);
        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + "auth/access-denied",
                "Access Denied",
                403,
                "You do not have permission to access this resource.",
                correlationId
        );
        return ResponseEntity.status(403).body(problem);
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ProblemDetail> handleResponseStatusException(ResponseStatusException ex) {
        String correlationId = MDC.get("correlationId");
        int status = ex.getStatusCode().value();
        String reason = ex.getReason() != null ? ex.getReason() : "Action not allowed";
        
        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + "auth/response-status",
                ex.getStatusCode().toString(),
                status,
                reason,
                correlationId
        );
        return ResponseEntity.status(status).body(problem);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleGeneric(Exception ex) {
        String correlationId = MDC.get("correlationId");
        log.error("Unhandled exception [correlationId={}]", correlationId, ex);
        ProblemDetail problem = ProblemDetail.of(
                ERROR_BASE_URL + "internal/server-error",
                "Internal Server Error",
                500,
                "An unexpected error occurred. Reference correlationId for investigation.",
                correlationId
        );
        return ResponseEntity.status(500).body(problem);
    }
}
