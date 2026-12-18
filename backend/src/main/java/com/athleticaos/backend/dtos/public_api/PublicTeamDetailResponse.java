package com.athleticaos.backend.dtos.public_api;

import com.athleticaos.backend.enums.TeamType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class PublicTeamDetailResponse {
    private UUID id;
    private String name;
    private String shortName;
    private String slug;
    private String logoUrl;
    private String category;
    private String ageGroup;
    private String division;
    private String state;
    private TeamType teamType;
    private String countryCode;
    private String organisationName;
    private PublicOrganisationRef organisation;
    private List<PublicOrganisationRef> affiliation;
    private List<PublicPlayerSummary> players;

    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class TournamentSummary {
        private UUID id;
        private String name;
        private String status;
    }
    private List<TournamentSummary> tournaments;
}

