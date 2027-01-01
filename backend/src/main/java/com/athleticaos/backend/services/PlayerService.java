package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.player.PlayerCreateRequest;
import com.athleticaos.backend.dtos.player.PlayerUpdateRequest;

import java.util.List;
import java.util.UUID;

public interface PlayerService {
    List<PlayerResponse> getAllPlayers(UUID organisationId, UUID teamId);

    com.athleticaos.backend.dtos.common.PageResponse<PlayerResponse> getPlayersPage(
            int page,
            Integer size,
            String search,
            String status,
            UUID organisationId,
            UUID teamId,
            Integer birthYear,
            String gender,
            String sort);

    java.util.Map<String, Long> getPlayerStatusCounts(
            String search,
            UUID organisationId,
            UUID teamId,
            Integer birthYear,
            String gender);

    /**
     * Exports the players matching the admin directory filters, within the caller's scope, as CSV.
     * Contact details, addresses and medical notes are never included.
     */
    com.athleticaos.backend.dtos.player.PlayerExportResult exportPlayersCsv(
            String search,
            String status,
            UUID organisationId,
            UUID teamId,
            Integer birthYear,
            String gender,
            String sort);

    PlayerResponse getPlayerById(UUID id);

    PlayerResponse getPlayerInScope(String idOrSlug);

    PlayerResponse createPlayer(PlayerCreateRequest request);

    List<PlayerResponse> createBulkPlayers(List<PlayerCreateRequest> requests);

    com.athleticaos.backend.dtos.player.PlayerBatchResponse createBatchPlayers(UUID teamId, List<com.athleticaos.backend.dtos.player.PlayerRowDTO> requests);

    PlayerResponse updatePlayer(UUID id, PlayerUpdateRequest request);

    PlayerResponse toggleStatus(UUID id);

    void deletePlayer(UUID id);

    PlayerResponse getPlayerBySlug(String slug);

    PlayerResponse getPlayerByEmail(String email);

    void regenerateAllSlugs();
}
