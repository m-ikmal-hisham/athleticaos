package com.athleticaos.backend.controllers;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.player.PlayerCreateRequest;
import com.athleticaos.backend.dtos.player.PlayerUpdateRequest;
import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/players")
@RequiredArgsConstructor
@Slf4j
public class PlayerController {

    private final PlayerService playerService;
    private final PlayerMatchesService playerMatchesService;
    private final PlayerRepository playerRepository;
    private final AuditLogger auditLogger;

    @GetMapping(params = "!page")
    public ResponseEntity<List<PlayerResponse>> getAllPlayers(
            @RequestParam(required = false) UUID organisationId,
            @RequestParam(required = false) UUID teamId) {
        return ResponseEntity.ok(playerService.getAllPlayers(organisationId, teamId));
    }

    @GetMapping(params = "page")
    public ResponseEntity<com.athleticaos.backend.dtos.common.PageResponse<PlayerResponse>> getPlayersPage(
            @RequestParam int page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID organisationId,
            @RequestParam(required = false) UUID teamId,
            @RequestParam(required = false) String sort) {
        return ResponseEntity.ok(playerService.getPlayersPage(page, size, search, status, organisationId, teamId, sort));
    }

    @GetMapping("/status-counts")
    public ResponseEntity<java.util.Map<String, Long>> getPlayerStatusCounts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) UUID organisationId,
            @RequestParam(required = false) UUID teamId) {
        return ResponseEntity.ok(playerService.getPlayerStatusCounts(search, organisationId, teamId));
    }

    @GetMapping("/me")
    public ResponseEntity<PlayerResponse> getCurrentPlayer(java.security.Principal principal) {
        if (principal == null) {
            return ResponseEntity.status(401).build();
        }
        return ResponseEntity.ok(playerService.getPlayerByEmail(principal.getName()));
    }

    @GetMapping("/{idOrSlug}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PlayerResponse> getPlayerById(@PathVariable String idOrSlug) {
        return ResponseEntity.ok(playerService.getPlayerInScope(idOrSlug));
    }

    @GetMapping("/{id}/matches")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PlayerMatchesPageResponse> getPlayerMatches(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID tournamentId,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false) Integer size) {
        return ResponseEntity.ok(playerMatchesService.getAdminPlayerMatches(id, tournamentId, page, size));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ROLE_CLUB_ADMIN', 'ROLE_SUPER_ADMIN')")
    public ResponseEntity<PlayerResponse> createPlayer(
            @RequestBody @Valid PlayerCreateRequest request,
            HttpServletRequest httpRequest) {
        PlayerResponse response = playerService.createPlayer(request);

        // Audit log
        Player player = playerRepository.findByIdWithPerson(response.id()).orElse(null);
        if (player != null) {
            auditLogger.logPlayerCreated(player, httpRequest);
        }

        return ResponseEntity.ok(response);
    }

    @PostMapping("/bulk")
    @PreAuthorize("hasAnyAuthority('ROLE_CLUB_ADMIN', 'ROLE_SUPER_ADMIN')")
    public ResponseEntity<List<PlayerResponse>> createBulkPlayers(
            @RequestBody @Valid List<PlayerCreateRequest> requests,
            HttpServletRequest httpRequest) {
        log.info("Admin creating bulk players (size: {})", requests.size());
        List<PlayerResponse> responses = playerService.createBulkPlayers(requests);
        int createdCount = responses != null ? responses.size() : 0;
        int failedCount = requests != null ? requests.size() - createdCount : 0;
        auditLogger.logBulkAction("BULK_PLAYER_IMPORT", "PLAYER",
                String.format("Bulk imported players: %d created, %d failed", createdCount, failedCount),
                httpRequest);
        return ResponseEntity.ok(responses);
    }

    @PutMapping("/{idOrSlug}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLUB_ADMIN', 'ROLE_SUPER_ADMIN')")
    public ResponseEntity<PlayerResponse> updatePlayer(
            @PathVariable String idOrSlug,
            @RequestBody @Valid PlayerUpdateRequest request,
            HttpServletRequest httpRequest) {
        UUID id = resolveId(idOrSlug);
        PlayerResponse response = playerService.updatePlayer(id, request);

        // Audit log
        Player player = playerRepository.findByIdWithPerson(id).orElse(null);
        if (player != null) {
            auditLogger.logPlayerUpdated(player, httpRequest);
        }

        return ResponseEntity.ok(response);
    }

    @DeleteMapping("/{idOrSlug}")
    @PreAuthorize("hasAnyAuthority('ROLE_CLUB_ADMIN', 'ROLE_SUPER_ADMIN')")
    public ResponseEntity<Void> deletePlayer(
            @PathVariable String idOrSlug,
            HttpServletRequest httpRequest) {

        UUID id = resolveId(idOrSlug);
        Player player = playerRepository.findByIdWithPerson(id).orElse(null);

        playerService.deletePlayer(id);

        if (player != null) {
            auditLogger.logPlayerDeleted(player, httpRequest);
        }

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/regenerate-slugs")
    @PreAuthorize("hasAuthority('ROLE_SUPER_ADMIN')")
    public ResponseEntity<Void> regenerateSlugs() {
        playerService.regenerateAllSlugs();
        return ResponseEntity.ok().build();
    }

    private boolean isValidUUID(String str) {
        try {
            UUID.fromString(str);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private UUID resolveId(String idOrSlug) {
        if (isValidUUID(idOrSlug)) {
            return UUID.fromString(idOrSlug);
        } else {
            return playerService.getPlayerBySlug(idOrSlug).id();
        }
    }
}
