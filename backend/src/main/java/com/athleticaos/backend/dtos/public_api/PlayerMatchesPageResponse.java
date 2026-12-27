package com.athleticaos.backend.dtos.public_api;

import java.util.List;

public record PlayerMatchesPageResponse(
        List<PlayerMatchHistoryItemResponse> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        List<PlayerTournamentSummaryResponse> summary
) {}
