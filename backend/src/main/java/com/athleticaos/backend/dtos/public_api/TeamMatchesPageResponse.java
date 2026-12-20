package com.athleticaos.backend.dtos.public_api;

import java.util.List;

public record TeamMatchesPageResponse(
        List<PublicMatchFeedItemResponse> items,
        String view,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean hasNext,
        TeamMatchCounts counts
) {
}
