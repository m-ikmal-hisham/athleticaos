package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;

import java.util.UUID;

public interface PlayerMatchesService {

    PlayerMatchesPageResponse getPublicPlayerMatches(
            String idOrSlug,
            UUID tournamentId,
            int page,
            Integer size);

    PlayerMatchesPageResponse getAdminPlayerMatches(
            UUID playerId,
            UUID tournamentId,
            int page,
            Integer size);
}
