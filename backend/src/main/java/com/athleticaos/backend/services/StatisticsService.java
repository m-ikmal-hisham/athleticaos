package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.stats.PlayerStatsResponse;
import com.athleticaos.backend.dtos.stats.TeamStatsResponse;
import com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse;
import com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse;

import java.util.List;
import java.util.UUID;

public interface StatisticsService {

    TournamentStatsSummaryResponse getTournamentSummary(UUID tournamentId, UUID categoryId);

    List<PlayerStatsResponse> getPlayerStatsForTournament(UUID tournamentId, UUID categoryId);

    List<TeamStatsResponse> getTeamStatsForTournament(UUID tournamentId, UUID categoryId);

    TournamentLeaderboardResponse getTournamentLeaderboard(UUID tournamentId, UUID categoryId);

    com.athleticaos.backend.dtos.public_api.PublicTournamentStatsResponse getPublicTournamentStats(
            UUID tournamentId, UUID categoryId);

    PlayerStatsResponse getPlayerStatsAcrossTournaments(UUID playerId);

    /**
     * Get player stats optionally scoped to a specific tournament.
     * When tournamentId is null, returns career stats across all tournaments.
     * When tournamentId is provided, returns stats for that tournament only.
     */
    PlayerStatsResponse getPlayerStats(UUID playerId, UUID tournamentId);

    /**
     * Get public player stats restricted to published, non-deleted tournaments and
     * non-deleted, non-BYE matches.
     */
    PlayerStatsResponse getPublicPlayerStats(UUID playerId, UUID tournamentId);

    TeamStatsResponse getTeamStats(UUID teamId, UUID tournamentId);

    TeamStatsResponse getPublicTeamStats(UUID teamId, UUID tournamentId);

    // Centralized Scoring Logic
    int getPointsForEventType(com.athleticaos.backend.enums.MatchEventType type);

    com.athleticaos.backend.dtos.public_api.PublicTeamStatsResponse calculateTeamMatchStats(
            List<com.athleticaos.backend.entities.MatchEvent> events, String teamName);
}
