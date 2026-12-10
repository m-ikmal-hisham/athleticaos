package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceBreakdownResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceHourlyResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceSummaryResponse;
import com.athleticaos.backend.dtos.analytics.AudienceDtos.AudienceTopResponse;
import com.athleticaos.backend.services.analytics.AudienceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Super-admin read-only endpoints for public site visitor analytics (story #237).
 */
@RestController
@RequestMapping("/api/admin/audience")
@RequiredArgsConstructor
@Tag(name = "Audience Analytics", description = "Super-admin read-only public visitor analytics")
public class AudienceController {

    private static final MediaType TEXT_CSV_UTF8 = new MediaType("text", "csv", StandardCharsets.UTF_8);

    private final AudienceService audienceService;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    @Operation(summary = "Get audience summary and daily series")
    public ResponseEntity<AudienceSummaryResponse> getSummary(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) String entityRef) {
        return ResponseEntity.ok(audienceService.getSummary(from, to, entityType, entityId, entityRef));
    }

    @GetMapping("/breakdown")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    @Operation(summary = "Get audience breakdown by dimension")
    public ResponseEntity<AudienceBreakdownResponse> getBreakdown(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam String dimension,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) String entityRef) {
        return ResponseEntity.ok(audienceService.getBreakdown(from, to, dimension, entityType, entityId, entityRef));
    }

    @GetMapping("/top")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    @Operation(summary = "Get top 20 entities by public views")
    public ResponseEntity<AudienceTopResponse> getTop(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam String entityType) {
        return ResponseEntity.ok(audienceService.getTopEntities(from, to, entityType));
    }

    @GetMapping("/hourly")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    @Operation(summary = "Get hourly audience traffic for a single Malaysia calendar day (last 90 days)")
    public ResponseEntity<AudienceHourlyResponse> getHourly(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) String entityRef) {
        return ResponseEntity.ok(audienceService.getHourly(day, entityType, entityId, entityRef));
    }

    @GetMapping(value = "/export.csv", produces = "text/csv; charset=UTF-8")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    @Operation(summary = "Export daily audience breakdown by page type, device, and language as CSV")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String entityType,
            @RequestParam(required = false) UUID entityId,
            @RequestParam(required = false) String entityRef) {
        String csv = audienceService.exportCsv(from, to, entityType, entityId, entityRef);
        String filename = "audience-" + from + "-to-" + to + ".csv";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(TEXT_CSV_UTF8);
        headers.setContentDisposition(ContentDisposition.attachment().filename(filename).build());
        headers.setCacheControl(CacheControl.noStore());
        return ResponseEntity.ok()
                .headers(headers)
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
