package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.public_api.TeamMatchesPageResponse;

import java.util.UUID;

public interface TeamMatchesService {

    TeamMatchesPageResponse getPublicTeamMatches(
            String idOrSlug,
            String view,
            UUID tournamentId,
            int page,
            Integer size);

    TeamMatchesPageResponse getAdminTeamMatches(
            UUID teamId,
            String view,
            UUID tournamentId,
            int page,
            Integer size);
}
