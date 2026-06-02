package com.trustauth.platform.audit.service;

// TrustAuth | Module: audit | Spec: TECH_SPEC_32_AUDIT_P1_EXPORT.md
import com.fasterxml.jackson.databind.ObjectMapper;
import com.trustauth.platform.audit.dto.AuditEventDto;
import com.trustauth.platform.audit.entity.AuditEvent;
import com.trustauth.platform.audit.repository.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.OutputStream;
import java.io.PrintWriter;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AuditExportService {

    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;

    private static final int MAX_EXPORT_DAYS = 90;
    private static final String CSV_HEADER =
        "id,eventType,userId,correlationId,ipAddress,tenantId,createdAt\n";

    /**
     * Validate the requested date range.
     * Throws IllegalArgumentException (→ 400 via GlobalExceptionHandler) if range > 90 days.
     */
    public void validateDateRange(OffsetDateTime from, OffsetDateTime to) {
        if (from != null && to != null) {
            long days = ChronoUnit.DAYS.between(from, to);
            if (days > MAX_EXPORT_DAYS) {
                throw new IllegalArgumentException(
                    "Export range cannot exceed " + MAX_EXPORT_DAYS + " days. " +
                    "Requested range: " + days + " days."
                );
            }
            if (from.isAfter(to)) {
                throw new IllegalArgumentException("'from' must be before 'to'.");
            }
        }
    }

    /**
     * Streams matching audit events as CSV rows directly to the HTTP response.
     * Uses a scrolling page approach (1000 rows per batch) to stay memory-safe.
     */
    @Transactional(readOnly = true)
    public StreamingResponseBody streamCsv(UUID userId, String eventType,
                                           OffsetDateTime from, OffsetDateTime to) {
        return outputStream -> {
            try (PrintWriter writer = new PrintWriter(outputStream)) {
                writer.print(CSV_HEADER);
                writer.flush();

                int page = 0;
                final int batchSize = 1000;
                List<AuditEvent> batch;

                do {
                    batch = auditEventRepository.findForExport(
                        userId, eventType, from, to,
                        PageRequest.of(page, batchSize)
                    ).getContent();

                    for (AuditEvent event : batch) {
                        writer.printf("%s,%s,%s,%s,%s,%s,%s%n",
                            csvEscape(event.getId() != null ? event.getId().toString() : ""),
                            csvEscape(event.getEventType()),
                            csvEscape(event.getUserId() != null ? event.getUserId().toString() : ""),
                            csvEscape(event.getCorrelationId()),
                            csvEscape(event.getIpAddress()),
                            csvEscape(event.getTenantId()),
                            csvEscape(event.getCreatedAt() != null ? event.getCreatedAt().toString() : "")
                        );
                    }
                    writer.flush();
                    page++;

                } while (batch.size() == batchSize);

                log.info("CSV export complete: pages={} batchSize={}", page, batchSize);
            }
        };
    }

    /**
     * Streams matching audit events as a JSON array directly to the HTTP response.
     */
    @Transactional(readOnly = true)
    public StreamingResponseBody streamJson(UUID userId, String eventType,
                                            OffsetDateTime from, OffsetDateTime to) {
        return outputStream -> {
            outputStream.write("[".getBytes());
            boolean first = true;

            int page = 0;
            final int batchSize = 1000;
            List<AuditEvent> batch;

            do {
                batch = auditEventRepository.findForExport(
                    userId, eventType, from, to,
                    PageRequest.of(page, batchSize)
                ).getContent();

                for (AuditEvent event : batch) {
                    if (!first) {
                        outputStream.write(",".getBytes());
                    }
                    objectMapper.writeValue(outputStream, toDto(event));
                    outputStream.flush();
                    first = false;
                }
                page++;

            } while (batch.size() == batchSize);

            outputStream.write("]".getBytes());
            log.info("JSON export complete: pages={} batchSize={}", page, batchSize);
        };
    }

    private AuditEventDto toDto(AuditEvent event) {
        Object payloadObj = null;
        if (event.getPayload() != null) {
            try {
                payloadObj = objectMapper.readValue(event.getPayload(), Object.class);
            } catch (Exception e) {
                payloadObj = event.getPayload();
            }
        }
        return AuditEventDto.builder()
            .id(event.getId())
            .eventType(event.getEventType())
            .userId(event.getUserId())
            .correlationId(event.getCorrelationId())
            .ipAddress(event.getIpAddress())
            .payload(payloadObj)
            .createdAt(event.getCreatedAt())
            .build();
    }

    private String csvEscape(String value) {
        if (value == null) return "";
        // Escape commas and quotes per RFC 4180
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
