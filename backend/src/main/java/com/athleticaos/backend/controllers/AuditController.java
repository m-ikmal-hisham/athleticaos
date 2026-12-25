package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.audit.AuditLogResponse;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.AuditLogService;
import com.athleticaos.backend.services.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.Set;
import java.util.UUID;

/**
 * Controller for audit log endpoints.
 * Provides role-based access to audit logs with proper scoping.
 */
@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class AuditController {

    private final AuditLogService auditLogService;
    private final UserService userService;
    private final AccessScopeService accessScopeService;
    private final TeamRepository teamRepository;

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ADMIN_AUTHORITIES = Set.of(
            "ROLE_SUPER_ADMIN",
            "ROLE_ORG_ADMIN",
            "ROLE_CLUB_ADMIN");

    /**
     * Get recent audit logs globally (SUPER_ADMIN only).
     */
    @GetMapping("/recent/global")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    public ResponseEntity<Page<AuditLogResponse>> getRecentGlobal(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        Pageable pageable = createPageable(page, size);
        Page<AuditLogResponse> logs = auditLogService.getRecentGlobal(pageable);
        return ResponseEntity.ok(logs);
    }

    /**
     * Get recent audit logs for a specific organisation.
     * Validates that the requesting user has access to the organisation.
     */
    @GetMapping("/recent/org/{orgId}")
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN')")
    public ResponseEntity<Page<AuditLogResponse>> getRecentForOrg(
            @PathVariable UUID orgId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        // Validate access to organisation
        Set<UUID> accessibleOrgIds = userService.getAccessibleOrgIdsForCurrentUser();

        // If accessibleOrgIds is null, user is SUPER_ADMIN and can access all
        if (accessibleOrgIds != null && !accessibleOrgIds.contains(orgId)) {
            return ResponseEntity.status(403).build();
        }

        Pageable pageable = createPageable(page, size);
        Page<AuditLogResponse> logs = auditLogService.getRecentForOrg(orgId, pageable);
        return ResponseEntity.ok(logs);
    }

    /**
     * Get recent audit logs for a specific user.
     * Validates that the requesting user has access to view the target user's logs.
     */
    @GetMapping("/recent/user/{userId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Page<AuditLogResponse>> getRecentForUser(
            @PathVariable UUID userId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {

        var currentUser = userService.getCurrentUser();

        // Users can always view their own logs
        if (!currentUser.getId().equals(userId)) {
            if (!hasAdminAuthority(authentication)) {
                return ResponseEntity.status(403).build();
            }

            // For viewing other users' logs, check if they're in the same organisation
            // hierarchy
            Set<UUID> accessibleOrgIds = userService.getAccessibleOrgIdsForCurrentUser();

            var targetUser = userService.getUserById(userId);
            UUID targetOrgId = targetUser.getOrganisationId();

            // If accessibleOrgIds is null (SUPER_ADMIN), allow access
            // Otherwise, check if target user's org is in accessible orgs
            if (accessibleOrgIds != null &&
                    (targetOrgId == null || !accessibleOrgIds.contains(targetOrgId))) {
                return ResponseEntity.status(403).build();
            }
        }

        Pageable pageable = createPageable(page, size);
        Page<AuditLogResponse> logs = auditLogService.getRecentForUser(userId, pageable);
        return ResponseEntity.ok(logs);
    }

    /**
     * Get recent audit logs for a specific entity.
     * Access control is based on organisation scope.
     */
    @GetMapping("/recent/entity")
    @PreAuthorize("hasAnyAuthority('ROLE_SUPER_ADMIN', 'ROLE_ORG_ADMIN', 'ROLE_CLUB_ADMIN')")
    public ResponseEntity<Page<AuditLogResponse>> getRecentForEntity(
            @RequestParam String entityType,
            @RequestParam UUID entityId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {

        if (!accessScopeService.isSuperAdmin() && !canAdminReadEntity(entityType, entityId)) {
            return ResponseEntity.status(403).build();
        }

        Pageable pageable = createPageable(page, size);
        Page<AuditLogResponse> logs = auditLogService.getRecentForEntity(entityType, entityId, pageable);
        return ResponseEntity.ok(logs);
    }

    private boolean canAdminReadEntity(String entityType, UUID entityId) {
        if ("TEAM".equals(entityType)) {
            return teamRepository.findByIdWithOrganisation(entityId)
                    .map(accessScopeService::isTeamInScope)
                    .orElse(false);
        }
        if ("ORGANISATION".equals(entityType)) {
            return accessScopeService.isOrganisationInScope(entityId);
        }
        return false;
    }

    private boolean hasAdminAuthority(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(ADMIN_AUTHORITIES::contains);
    }

    /**
     * Creates a Pageable with size constraints.
     */
    private Pageable createPageable(int page, int size) {
        int validatedSize = Math.min(size, MAX_PAGE_SIZE);
        validatedSize = Math.max(validatedSize, 1);
        return PageRequest.of(page, validatedSize);
    }
}
