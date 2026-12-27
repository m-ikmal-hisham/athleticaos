package com.athleticaos.backend.services;

import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.User;

import java.util.Set;
import java.util.UUID;

public interface AccessScopeService {

    boolean isSuperAdmin();

    Set<UUID> getAccessibleOrgIds();

    boolean isOrganisationInScope(UUID organisationId);

    boolean isTeamInScope(Team team);

    boolean isPersonInScope(UUID personId);

    boolean isPlayerInScope(Player player);

    boolean isUserInScope(User user);

    UUID getCurrentUserId();

    boolean isTournamentInScope(Tournament tournament);

    boolean isTournamentInScope(UUID tournamentId);

    boolean isUserAssignedToTournament(UUID tournamentId, UUID userId);

    boolean isUserAssignedToMatch(UUID matchId, UUID userId);

    boolean isUserAssignedToMatch(Match match, UUID userId);

    boolean isUserParticipatingInTournament(UUID tournamentId);

    boolean canReadTournament(Tournament tournament);

    boolean canReadTournament(UUID tournamentId);

    boolean canReadMatch(Match match);

    boolean canReadMatch(UUID matchId);

    boolean canWriteMatch(Match match);

    boolean canWriteMatch(UUID matchId);

    Set<UUID> getAccessibleTournamentIds();

    /**
     * Tournaments the current user can read even while unpublished (draft):
     * returns {@code null} for super admins (unrestricted), otherwise the union of
     * tournaments organised by the user's accessible organisations and tournaments
     * where the user is assigned as a tournament or match official.
     * Unlike {@link #getAccessibleTournamentIds()}, this intentionally excludes
     * tournaments where the user's organisation only participates as a team, so
     * another organiser's unpublished drafts are never exposed.
     */
    Set<UUID> getOrganiserOrAssignedTournamentIds();
}
