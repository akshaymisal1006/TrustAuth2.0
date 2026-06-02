package com.trustauth.platform.audit.controller;

// TrustAuth | Module: audit | Spec: TECH_SPEC_31_AUDIT_P0_SEARCH_REQUEST.md, TECH_SPEC_32_AUDIT_P1_EXPORT.md, TECH_SPEC_34_AUDIT_P2_STATS.md, TECH_SPEC_36_AUDIT_P3_PAYLOAD_SEARCH.md
import com.trustauth.platform.audit.dto.AuditEventDto;
import com.trustauth.platform.audit.dto.AuditSearchRequest;
import com.trustauth.platform.audit.dto.AuditStatsDto;
import com.trustauth.platform.audit.service.AuditExportService;
import com.trustauth.platform.audit.service.AuditService;
import com.trustauth.platform.audit.service.AuditStatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/audit-logs")
@Tag(name = "Audit", description = "Audit log queries — requires ADMIN role")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

    private final AuditService auditService;
    private final AuditExportService auditExportService;
    private final AuditStatsService auditStatsService;

    @GetMapping
    @Operation(
        summary = "Query audit logs",
        description = "Returns a paginated list of audit events. All filters are optional. " +
                      "Maximum page size is 100."
    )
    @ApiResponse(responseCode = "200", description = "Paginated audit log results")
    @ApiResponse(responseCode = "400", description = "Invalid query parameters (e.g. size > 100)")
    @ApiResponse(responseCode = "401", description = "Not authenticated")
    @ApiResponse(responseCode = "403", description = "Not authorized — requires ADMIN role")
    public ResponseEntity<Page<AuditEventDto>> getAuditLogs(
            @Valid @ModelAttribute AuditSearchRequest request) {

        Page<AuditEventDto> result = auditService.findAuditEvents(
            request.getUserId(),
            request.getEventType(),
            request.getFrom(),
            request.getTo(),
            request.getKeyword(),
            request.getPage(),
            request.getSize()
        );
        return ResponseEntity.ok(result);
    }

    @GetMapping("/export")
    @Operation(
        summary = "Export audit logs",
        description = "Streams all matching audit events as CSV or JSON. " +
                      "Date range must not exceed 90 days. " +
                      "Use format=csv (default) or format=json."
    )
    @ApiResponse(responseCode = "200", description = "File download stream")
    @ApiResponse(responseCode = "400", description = "Date range exceeds 90 days, or from > to")
    @ApiResponse(responseCode = "403", description = "Requires ADMIN role")
    public ResponseEntity<StreamingResponseBody> exportAuditLogs(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) String eventType,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to,
            @RequestParam(defaultValue = "csv") String format) {

        auditExportService.validateDateRange(from, to);

        String filename = "audit-export-" + LocalDate.now() + "." + format;
        MediaType mediaType = "json".equalsIgnoreCase(format)
            ? MediaType.APPLICATION_JSON
            : MediaType.parseMediaType("text/csv");

        StreamingResponseBody body = "json".equalsIgnoreCase(format)
            ? auditExportService.streamJson(userId, eventType, from, to)
            : auditExportService.streamCsv(userId, eventType, from, to);

        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
            .contentType(mediaType)
            .body(body);
    }

    @GetMapping("/stats")
    @Operation(
        summary = "Audit log statistics",
        description = "Returns aggregated statistics for the given time window. " +
                      "Defaults to last 7 days if no date range provided."
    )
    @ApiResponse(responseCode = "200", description = "Aggregated audit statistics")
    @ApiResponse(responseCode = "403", description = "Requires ADMIN role")
    public ResponseEntity<AuditStatsDto> getAuditStats(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime to) {

        return ResponseEntity.ok(auditStatsService.getStats(from, to));
    }
}
