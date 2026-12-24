package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.playerteam.AssignPlayerRequest;
import com.athleticaos.backend.dtos.playerteam.PlayerInTeamDTO;

import java.util.List;
import java.util.UUID;

public interface PlayerTeamService {

    /**
     * Assign a player to a team
     */
    void assignPlayerToTeam(AssignPlayerRequest request);

    /**
     * Remove a player from a team
     */
    void removePlayerFromTeam(UUID playerId, UUID teamId);

    /**
     * Remove players from a team in bulk
     */
    void removePlayersFromTeam(List<UUID> playerIds, UUID teamId);

    /**
     * Get all players in a team (roster)
     */
    List<PlayerInTeamDTO> getTeamRoster(UUID teamId, UUID tournamentId);

    /**
     * Get all players in a team (roster) within caller's organisation scope
     */
    List<PlayerInTeamDTO> getTeamRosterInScope(UUID teamId, UUID tournamentId);

    /**
     * Get public team roster with stats restricted to publicly visible tournaments.
     * Returns an empty list if tournamentId refers to a non-public tournament.
     */
    List<PlayerInTeamDTO> getPublicTeamRoster(UUID teamId, UUID tournamentId);

    /**
     * Get all teams a player is assigned to
     */
    List<UUID> getPlayerTeamIds(UUID playerId);
}
