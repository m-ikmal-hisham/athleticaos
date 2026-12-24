package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.PublicHttpCache;
import com.athleticaos.backend.dtos.match.MatchResponse;
import com.athleticaos.backend.dtos.public_api.*;
import com.athleticaos.backend.dtos.standing.StandingsResponse;
import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.services.MatchService;
import com.athleticaos.backend.services.StandingsService;
import com.athleticaos.backend.services.TournamentService;
import com.athleticaos.backend.utils.MatchEventNotes;
import lombok.RequiredArgsConstructor;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class PublicTournamentController {

    private static final Set<MatchEventType> PUBLIC_EVENT_TYPES = Collections.unmodifiableSet(EnumSet.of(
            MatchEventType.TRY,
            MatchEventType.SUPER_TRY,
            MatchEventType.CONVERSION,
            MatchEventType.PENALTY,
            MatchEventType.DROP_GOAL,
            MatchEventType.PENALTY_TRY,
            MatchEventType.YELLOW_CARD,
            MatchEventType.RED_CARD,
            MatchEventType.SUBSTITUTION,
            MatchEventType.SCRUM,
            MatchEventType.LINEOUT
    ));

    private final TournamentService tournamentService;
    private final MatchService matchService;
    private final StandingsService standingsService;
    private final com.athleticaos.backend.repositories.TournamentTeamRepository tournamentTeamRepository;
    private final com.athleticaos.backend.repositories.MatchEventRepository matchEventRepository;
    private final com.athleticaos.backend.repositories.MatchRepository matchRepository;
    private final com.athleticaos.backend.repositories.OrganisationRepository organisationRepository;
    private final com.athleticaos.backend.services.TournamentCategoryService categoryService;
    private final com.athleticaos.backend.services.StatisticsService statisticsService;
    private final com.athleticaos.backend.repositories.MatchOfficialRepository matchOfficialRepository;
    private final com.athleticaos.backend.repositories.TournamentStageRepository stageRepository;
    private final com.athleticaos.backend.services.MatchLineupService matchLineupService;
    private final com.athleticaos.backend.mappers.PublicMatchMapper publicMatchMapper;

    private com.athleticaos.backend.services.PublicLogoUrlResolver publicLogoUrlResolver = new com.athleticaos.backend.services.PublicLogoUrlResolver();

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setPublicLogoUrlResolver(com.athleticaos.backend.services.PublicLogoUrlResolver resolver) {
        if (resolver != null) {
            this.publicLogoUrlResolver = resolver;
        }
    }

    @GetMapping("/tournaments")
    public ResponseEntity<List<PublicTournamentSummaryResponse>> getPublicTournaments(
            @RequestParam(required = false) String seasonId,
            @RequestParam(required = false) String status) {

        // For MVP, fetching all published and filtering in memory if needed
        // In a real app, we'd pass filters to the service/repository
        List<TournamentResponse> tournaments = tournamentService.getPublishedTournaments();
        java.util.Map<UUID, com.athleticaos.backend.entities.Organisation> orgsById = batchLoadOrganisations(
                tournaments);

        List<PublicTournamentSummaryResponse> response = tournaments.stream()
                .map(t -> mapToPublicSummary(t, orgsById))
                .collect(Collectors.toList());

        return PublicHttpCache.ok(response);
    }

    @GetMapping("/tournaments/featured")
    public ResponseEntity<List<PublicTournamentSummaryResponse>> getFeaturedTournaments() {
        List<TournamentResponse> tournaments = tournamentService.getFeaturedTournaments();
        java.util.Map<UUID, com.athleticaos.backend.entities.Organisation> orgsById = batchLoadOrganisations(
                tournaments);

        List<PublicTournamentSummaryResponse> response = tournaments.stream()
                .map(t -> mapToPublicSummary(t, orgsById))
                .collect(Collectors.toList());

        return PublicHttpCache.ok(response);
    }

    @GetMapping("/tournaments/{idOrSlug}")
    public ResponseEntity<PublicTournamentDetailResponse> getTournamentDetail(@PathVariable String idOrSlug) {
        try {
            TournamentResponse tournament = fetchTournament(idOrSlug);

            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            PublicTournamentDetailResponse response = mapToPublicDetail(tournament);
            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/tournaments/{idOrSlug}/matches")
    public ResponseEntity<List<PublicMatchSummaryResponse>> getTournamentMatches(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) String stage,
            @RequestParam(required = false) UUID categoryId) {

        try {
            // Verify tournament is published
            TournamentResponse tournament = fetchTournament(idOrSlug);
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            List<MatchResponse> matches = matchService.getMatchesByTournament(tournament.getId());

            if (categoryId != null) {
                matches = matches.stream()
                        .filter(m -> m.getStage() != null && m.getStage().getCategoryId() != null &&
                                m.getStage().getCategoryId().equals(categoryId))
                        .collect(Collectors.toList());
            }

            // Fetch officials for the tournament
            List<com.athleticaos.backend.entities.MatchOfficial> allOfficials = matchOfficialRepository
                    .findByTournamentIdWithDetails(tournament.getId());
            java.util.Map<UUID, List<com.athleticaos.backend.dtos.official.MatchOfficialDTO>> officialsByMatch = allOfficials
                    .stream()
                    .collect(Collectors.groupingBy(
                            mo -> mo.getMatch().getId(),
                            Collectors.mapping(mo -> {
                                String name = "Unknown";
                                if (mo.getOfficial() != null) {
                                    if (mo.getOfficial().getPerson() != null) {
                                        name = mo.getOfficial().getPerson().getFirstName() + " "
                                                + mo.getOfficial().getPerson().getLastName();
                                    } else if (mo.getOfficial().getUser() != null) {
                                        name = mo.getOfficial().getUser().getFirstName() + " "
                                                + mo.getOfficial().getUser().getLastName();
                                    }
                                }
                                return com.athleticaos.backend.dtos.official.MatchOfficialDTO.builder()
                                        .id(mo.getId())
                                        .officialName(name)
                                        .assignedRole(mo.getAssignedRole())
                                        .officialRoleName(
                                                mo.getOfficialRole() != null ? mo.getOfficialRole().getName() : null)
                                        .isConfirmed(mo.isConfirmed())
                                        .build();
                            }, Collectors.toList())));

            // Batch-load stage display orders to avoid N+1 queries
            java.util.Map<UUID, com.athleticaos.backend.entities.TournamentStage> stageMap = new java.util.HashMap<>();
            java.util.Set<UUID> stageIds = matches.stream()
                    .filter(m -> m.getStage() != null && m.getStage().getId() != null)
                    .map(m -> {
                        try {
                            return UUID.fromString(m.getStage().getId());
                        } catch (Exception e) {
                            return null;
                        }
                    })
                    .filter(java.util.Objects::nonNull)
                    .collect(Collectors.toSet());
            if (!stageIds.isEmpty()) {
                stageRepository.findAllById(stageIds).forEach(s -> stageMap.put(s.getId(), s));
            }

            java.util.Map<UUID, String> publicTeamLogos = loadPublicTeamLogosForTournament(tournament.getId());

            List<PublicMatchSummaryResponse> response = matches.stream()
                    .map(m -> {
                        PublicMatchSummaryResponse summary = publicMatchMapper.mapToPublicMatchSummary(m, stageMap,
                                publicTeamLogos);
                        summary.setOfficials(officialsByMatch.getOrDefault(m.getId(), List.of()));
                        return summary;
                    })
                    .collect(Collectors.toList());

            return PublicHttpCache.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/matches/{idOrSlug}")
    public ResponseEntity<PublicMatchDetailResponse> getMatchDetail(@PathVariable String idOrSlug) {
        try {
            // Resolve UUID or matchCode
            UUID matchId;
            try {
                matchId = UUID.fromString(idOrSlug);
            } catch (IllegalArgumentException e) {
                // Not a UUID, try to find by matchCode
                MatchResponse matchByCode = matchService.getMatchByCode(idOrSlug);
                matchId = matchByCode.getId();
            }

            MatchResponse match = matchService.getMatchById(matchId);

            // Verify tournament is published
            TournamentResponse tournament = tournamentService.getTournamentById(match.getTournamentId());
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            PublicMatchDetailResponse response = mapToPublicMatchDetail(match);
            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/matches/{idOrSlug}/lineups")
    public ResponseEntity<PublicMatchLineupsResponse> getMatchLineups(@PathVariable String idOrSlug) {
        try {
            // Resolve match ID
            UUID matchId;
            try {
                matchId = UUID.fromString(idOrSlug);
            } catch (IllegalArgumentException e) {
                MatchResponse matchByCode = matchService.getMatchByCode(idOrSlug);
                matchId = matchByCode.getId();
            }

            MatchResponse match = matchService.getMatchById(matchId);

            // Verify tournament is published
            TournamentResponse tournament = tournamentService.getTournamentById(match.getTournamentId());
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            // Get lineups for both teams
            UUID homeTeamId = match.getHomeTeamId();
            UUID awayTeamId = match.getAwayTeamId();

            List<com.athleticaos.backend.dtos.roster.MatchLineupEntryDTO> homeEntries = matchLineupService
                    .getLineup(matchId, homeTeamId);
            List<com.athleticaos.backend.dtos.roster.MatchLineupEntryDTO> awayEntries = matchLineupService
                    .getLineup(matchId, awayTeamId);

            PublicMatchLineupsResponse response = PublicMatchLineupsResponse.builder()
                    .homeTeamName(match.getHomeTeamName())
                    .awayTeamName(match.getAwayTeamName())
                    .homeLineup(homeEntries.stream()
                            .map(e -> PublicMatchLineupsResponse.PublicLineupEntry.builder()
                                    .playerName(e.getPlayerName())
                                    .jerseyNumber(e.getJerseyNumber())
                                    .captain(e.isCaptain())
                                    .role(e.getRole() != null ? e.getRole().name() : "STARTER")
                                    .orderIndex(e.getOrderIndex())
                                    .positionDisplay(e.getPositionDisplay())
                                    .played(e.isPlayed())
                                    .substitutions(e.getSubstitutions() != null ? e.getSubstitutions().stream()
                                            .map(s -> PublicMatchLineupsResponse.PublicSubstitutionEntry.builder()
                                                    .minute(s.getMinute())
                                                    .direction(s.getDirection())
                                                    .otherPlayerName(s.getOtherPlayerName())
                                                    .otherJerseyNumber(s.getOtherJerseyNumber())
                                                    .build())
                                            .collect(Collectors.toList()) : Collections.emptyList())
                                    .build())
                            .collect(Collectors.toList()))
                    .awayLineup(awayEntries.stream()
                            .map(e -> PublicMatchLineupsResponse.PublicLineupEntry.builder()
                                    .playerName(e.getPlayerName())
                                    .jerseyNumber(e.getJerseyNumber())
                                    .captain(e.isCaptain())
                                    .role(e.getRole() != null ? e.getRole().name() : "STARTER")
                                    .orderIndex(e.getOrderIndex())
                                    .positionDisplay(e.getPositionDisplay())
                                    .played(e.isPlayed())
                                    .substitutions(e.getSubstitutions() != null ? e.getSubstitutions().stream()
                                            .map(s -> PublicMatchLineupsResponse.PublicSubstitutionEntry.builder()
                                                    .minute(s.getMinute())
                                                    .direction(s.getDirection())
                                                    .otherPlayerName(s.getOtherPlayerName())
                                                    .otherJerseyNumber(s.getOtherJerseyNumber())
                                                    .build())
                                            .collect(Collectors.toList()) : Collections.emptyList())
                                    .build())
                            .collect(Collectors.toList()))
                    .build();

            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/tournaments/{idOrSlug}/standings")
    public ResponseEntity<List<StandingsResponse>> getTournamentStandings(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) UUID categoryId) {
        try {
            // Verify tournament is published
            TournamentResponse tournament = fetchTournament(idOrSlug);
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            List<StandingsResponse> standings = standingsService.getStandings(tournament.getId());

            if (categoryId != null) {
                standings = standings.stream()
                        .filter(s -> categoryId.equals(s.getCategoryId()))
                        .collect(Collectors.toList());
            }
            java.util.Map<UUID, String> publicTeamLogos = loadPublicTeamLogosForTournament(tournament.getId());
            if (!publicTeamLogos.isEmpty()) {
                for (StandingsResponse entry : standings) {
                    if (entry.getTeamId() != null && publicTeamLogos.containsKey(entry.getTeamId())) {
                        entry.setTeamLogoUrl(publicTeamLogos.get(entry.getTeamId()));
                    }
                }
            }
            return PublicHttpCache.ok(standings);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/tournaments/{idOrSlug}/placement-round-robins")
    public ResponseEntity<List<com.athleticaos.backend.dtos.tournament.PublicPlacementRoundRobinResponse>> getTournamentPlacementRoundRobins(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) UUID categoryId) {
        try {
            TournamentResponse tournament = fetchTournament(idOrSlug);
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            List<com.athleticaos.backend.dtos.tournament.PublicPlacementRoundRobinResponse> roundRobins = standingsService
                    .getPlacementRoundRobins(tournament.getId(), categoryId);
            java.util.Map<UUID, String> publicTeamLogos = loadPublicTeamLogosForTournament(tournament.getId());
            if (!publicTeamLogos.isEmpty()) {
                for (var rr : roundRobins) {
                    if (rr.getTable() != null) {
                        for (var entry : rr.getTable()) {
                            if (entry.getTeamId() != null && publicTeamLogos.containsKey(entry.getTeamId())) {
                                entry.setTeamLogoUrl(publicTeamLogos.get(entry.getTeamId()));
                            }
                        }
                    }
                }
            }
            return PublicHttpCache.ok(roundRobins);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @GetMapping("/tournaments/{idOrSlug}/stats")
    public ResponseEntity<PublicTournamentStatsResponse> getTournamentStats(
            @PathVariable String idOrSlug,
            @RequestParam(required = false) UUID categoryId) {
        try {
            TournamentResponse tournament = fetchTournament(idOrSlug);
            if ("Draft".equalsIgnoreCase(tournament.getStatus())) {
                return ResponseEntity.notFound().build();
            }

            com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse leaderboard = statisticsService
                    .getTournamentLeaderboard(tournament.getId(), categoryId);
            com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse summary = statisticsService
                    .getTournamentSummary(tournament.getId(), categoryId);

            PublicTournamentStatsResponse response = mapToPublicStats(leaderboard, summary);
            return ResponseEntity.ok(response);
        } catch (EntityNotFoundException e) {
            return ResponseEntity.notFound().build();
        }
    }

    private TournamentResponse fetchTournament(String idOrSlug) {
        try {
            UUID uuid = UUID.fromString(idOrSlug);
            return tournamentService.getTournamentById(uuid);
        } catch (java.lang.IllegalArgumentException e) {
            return tournamentService.getTournamentBySlug(idOrSlug);
        }
    }

    // Mappers

    private PublicTournamentSummaryResponse mapToPublicSummary(
            TournamentResponse t,
            java.util.Map<UUID, com.athleticaos.backend.entities.Organisation> orgsById) {
        boolean logoPublicEligible = t.isPublished() && !"Draft".equalsIgnoreCase(t.getStatus());
        String resolvedLogo = logoPublicEligible
                ? publicLogoUrlResolver.resolve(
                        com.athleticaos.backend.services.PublicLogoAssetToken.EntityType.TOURNAMENT,
                        t.getId(),
                        t.getLogoUrl())
                : com.athleticaos.backend.utils.URLUtils.makeAbsolute(t.getLogoUrl());

        return PublicTournamentSummaryResponse.builder()
                .id(t.getId())
                .name(t.getName())
                .slug(t.getSlug())
                .level(t.getLevel())
                .seasonName(t.getSeasonName())
                .startDate(t.getStartDate())
                .endDate(t.getEndDate())
                .venue(t.getVenue())
                .isLive("Ongoing".equalsIgnoreCase(t.getStatus()))
                .isCompleted("Completed".equalsIgnoreCase(t.getStatus()))
                .organiserName("Organiser")
                .organiserBranding(buildOrganiserBranding(
                        t.getOrganiserOrgId() != null ? orgsById.get(t.getOrganiserOrgId()) : null))
                .competitionType(t.getCompetitionType())
                .logoUrl(resolvedLogo)
                .bannerUrl(com.athleticaos.backend.utils.URLUtils.makeAbsolute(t.getBannerUrl()))
                .livestreamUrl(t.getLivestreamUrl())
                .livestreamLinks(t.getLivestreamLinks())
                .featured(t.isFeatured())
                .build();
    }

    private java.util.Map<UUID, com.athleticaos.backend.entities.Organisation> batchLoadOrganisations(
            List<TournamentResponse> tournaments) {
        java.util.Set<UUID> orgIds = tournaments.stream()
                .map(TournamentResponse::getOrganiserOrgId)
                .filter(java.util.Objects::nonNull)
                .collect(Collectors.toSet());
        if (orgIds.isEmpty()) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, com.athleticaos.backend.entities.Organisation> map = new java.util.HashMap<>();
        organisationRepository.findAllById(orgIds).forEach(org -> map.put(org.getId(), org));
        return map;
    }

    private java.util.Map<UUID, String> loadPublicTeamLogosForTournament(UUID tournamentId) {
        if (tournamentId == null || tournamentTeamRepository == null) {
            return java.util.Map.of();
        }
        java.util.Map<UUID, String> result = new java.util.HashMap<>();
        var ttList = tournamentTeamRepository.findByTournamentIdWithTeamAndOrganisation(tournamentId);
        if (ttList == null) {
            return result;
        }
        for (var tt : ttList) {
            if (tt == null || tt.getTeam() == null || tt.getTeam().getId() == null) {
                continue;
            }
            var team = tt.getTeam();
            if (!PublicOrganisationController.isTeamPublic(team)) {
                continue;
            }
            var org = team.getOrganisation();
            String resolved = publicLogoUrlResolver.resolveTeamOrOrg(
                    team.getId(),
                    team.getLogoUrl(),
                    org != null ? org.getId() : null,
                    org != null ? org.getLogoUrl() : null);
            if (resolved != null) {
                result.put(team.getId(), resolved);
            }
        }
        return result;
    }

    private PublicTournamentDetailResponse mapToPublicDetail(TournamentResponse t) {
        // Fetch teams for this tournament with eager loading to prevent
        // LazyInitializationException
        List<PublicTeamSummary> teams = tournamentTeamRepository.findByTournamentIdWithTeamAndOrganisation(t.getId())
                .stream()
                .filter(tt -> tt.getTeam() != null) // Filter out broken references
                .map(tt -> {
                    var team = tt.getTeam();
                    var org = team.getOrganisation();
                    String resolvedTeamLogo = PublicOrganisationController.isTeamPublic(team)
                            ? publicLogoUrlResolver.resolveTeamOrOrg(
                                    team.getId(),
                                    team.getLogoUrl(),
                                    org != null ? org.getId() : null,
                                    org != null ? org.getLogoUrl() : null)
                            : com.athleticaos.backend.utils.URLUtils.makeAbsolute(
                                    team.getLogoUrl() != null && !team.getLogoUrl().isBlank()
                                            ? team.getLogoUrl()
                                            : (org != null ? org.getLogoUrl() : null));
                    return PublicTeamSummary.builder()
                            .id(team.getId())
                            .name(team.getName())
                            .slug(team.getSlug())
                            .shortName(team.getShortName())
                            .logoUrl(resolvedTeamLogo)
                            .teamType(team.getTeamType() != null ? team.getTeamType() : com.athleticaos.backend.enums.TeamType.CLUB)
                            .countryCode(team.getCountryCode())
                            .categoryId(tt.getCategory() != null ? tt.getCategory().getId() : null)
                            .categoryName(tt.getCategory() != null ? tt.getCategory().getName() : null)
                            .build();
                })
                .collect(Collectors.toList());

        // Fetch organiser name & branding in one lookup
        com.athleticaos.backend.entities.Organisation organiserOrg = null;
        if (t.getOrganiserOrgId() != null) {
            try {
                organiserOrg = organisationRepository.findById(t.getOrganiserOrgId()).orElse(null);
            } catch (Exception e) {
                // Fallback to default
            }
        }
        String organiserName = organiserOrg != null && organiserOrg.getName() != null ? organiserOrg.getName()
                : "Organiser";

        // Fetch categories
        List<PublicCategorySummary> categories = categoryService.getCategoriesByTournament(t.getId()).stream()
                .map(c -> PublicCategorySummary.builder()
                        .id(c.getId())
                        .name(c.getName())
                        .description(c.getDescription())
                        .build())
                .collect(Collectors.toList());

        String resolvedTournamentLogo = (t.isPublished() && !"Draft".equalsIgnoreCase(t.getStatus()))
                ? publicLogoUrlResolver.resolve(
                        com.athleticaos.backend.services.PublicLogoAssetToken.EntityType.TOURNAMENT,
                        t.getId(),
                        t.getLogoUrl())
                : com.athleticaos.backend.utils.URLUtils.makeAbsolute(t.getLogoUrl());

        return PublicTournamentDetailResponse.builder()
                .id(t.getId())
                .name(t.getName())
                .slug(t.getSlug())
                .level(t.getLevel())
                .seasonName(t.getSeasonName())
                .startDate(t.getStartDate())
                .endDate(t.getEndDate())
                .venue(t.getVenue())
                .isLive("Ongoing".equalsIgnoreCase(t.getStatus()))
                .isCompleted("Completed".equalsIgnoreCase(t.getStatus()))
                .organiserName(organiserName)
                .organiserBranding(buildOrganiserBranding(organiserOrg))
                .competitionType(t.getCompetitionType())
                .teams(teams)
                .categories(categories)
                .stages(List.of()) // Stages can be populated if TournamentStage is used
                .logoUrl(resolvedTournamentLogo)
                .bannerUrl(com.athleticaos.backend.utils.URLUtils.makeAbsolute(t.getBannerUrl()))
                .livestreamUrl(t.getLivestreamUrl())
                .livestreamLinks(t.getLivestreamLinks())
                .build();
    }

    private PublicOrganisationBranding getOrganiserBranding(UUID organiserId) {
        if (organiserId == null)
            return null;
        return organisationRepository.findById(organiserId)
                .map(this::buildOrganiserBranding)
                .orElse(null);
    }

    private PublicOrganisationBranding buildOrganiserBranding(com.athleticaos.backend.entities.Organisation org) {
        if (org == null) {
            return null;
        }
        String resolvedOrgLogo = PublicOrganisationController.isOrganisationPublic(org)
                ? publicLogoUrlResolver.resolve(
                        com.athleticaos.backend.services.PublicLogoAssetToken.EntityType.ORGANISATION,
                        org.getId(),
                        org.getLogoUrl())
                : com.athleticaos.backend.utils.URLUtils.makeAbsolute(org.getLogoUrl());
        return PublicOrganisationBranding.builder()
                .primaryColor(org.getPrimaryColor())
                .secondaryColor(org.getSecondaryColor())
                .accentColor(org.getAccentColor())
                .logoUrl(resolvedOrgLogo)
                .coverImageUrl(com.athleticaos.backend.utils.URLUtils.makeAbsolute(org.getCoverImageUrl()))
                .build();
    }

    private PublicMatchSummaryResponse mapToPublicMatchSummary(
            MatchResponse m,
            java.util.Map<UUID, com.athleticaos.backend.entities.TournamentStage> stageMap) {
        return publicMatchMapper.mapToPublicMatchSummary(m, stageMap);
    }

    private PublicMatchDetailResponse mapToPublicMatchDetail(MatchResponse m) {
        // Fetch match events
        List<com.athleticaos.backend.entities.MatchEvent> matchEvents = matchEventRepository.findByMatchId(m.getId());

        // Map match-fact events to public response (excluding INJURY, OTHER, and future unapproved types)
        List<PublicMatchEventResponse> events = matchEvents.stream()
                .filter(event -> event.getEventType() != null && PUBLIC_EVENT_TYPES.contains(event.getEventType()))
                .map(event -> {
                    String playerName = null;
                    if (event.getPlayer() != null && event.getPlayer().getPerson() != null) {
                        com.athleticaos.backend.entities.Player player = event.getPlayer();
                        playerName = player.getPerson().getFirstName() + " " + player.getPerson().getLastName();
                    }

                    String playerInName = null;
                    if (event.getEventType() == MatchEventType.SUBSTITUTION) {
                        if (event.getRelatedPlayer() != null && event.getRelatedPlayer().getPerson() != null) {
                            com.athleticaos.backend.entities.Player relatedPlayer = event.getRelatedPlayer();
                            playerInName = relatedPlayer.getPerson().getFirstName() + " "
                                    + relatedPlayer.getPerson().getLastName();
                        } else {
                            playerInName = MatchEventNotes.substitutedOnName(event.getNotes());
                        }
                    }

                    boolean secondYellow = event.getEventType() == MatchEventType.RED_CARD
                            && MatchEventNotes.isAutomaticRedCard(event.getNotes());

                    return PublicMatchEventResponse.builder()
                            .minute(event.getMinute())
                            .teamName(event.getTeam().getName())
                            .playerName(playerName)
                            .playerInName(playerInName)
                            .secondYellow(secondYellow)
                            .eventType(event.getEventType().name())
                            .points(statisticsService.getPointsForEventType(event.getEventType()))
                            .build();
                })
                .collect(Collectors.toList());

        // Calculate team stats
        PublicTeamStatsResponse homeStats = statisticsService.calculateTeamMatchStats(matchEvents, m.getHomeTeamName());
        PublicTeamStatsResponse awayStats = statisticsService.calculateTeamMatchStats(matchEvents, m.getAwayTeamName());

        UUID tournamentId = m.getTournamentId();
        PublicOrganisationBranding branding = null;
        boolean multipleVenues = false;
        java.util.List<com.athleticaos.backend.entities.LivestreamLink> livestreams = java.util.List.of();
        if (m.getLivestreamUrl() != null && !m.getLivestreamUrl().isBlank()) {
            livestreams = java.util.List
                    .of(new com.athleticaos.backend.entities.LivestreamLink(null, m.getLivestreamUrl()));
        }
        if (tournamentId != null) {
            TournamentResponse t = tournamentService.getTournamentById(tournamentId);
            branding = getOrganiserBranding(t.getOrganiserOrgId());
            if (livestreams.isEmpty() && t.getLivestreamLinks() != null) {
                livestreams = t.getLivestreamLinks();
            }
            // One scalar query. Loading and mapping every match of the tournament just to
            // count its
            // venues would put a 200-row read on the busiest public page.
            multipleVenues = matchRepository.countDistinctVenuesByTournamentId(tournamentId) > 1;
        }

        java.util.Map<UUID, String> publicTeamLogos = loadPublicTeamLogosForTournament(tournamentId);
        String resolvedHomeLogo = (m.getHomeTeamId() != null && publicTeamLogos.containsKey(m.getHomeTeamId()))
                ? publicTeamLogos.get(m.getHomeTeamId())
                : com.athleticaos.backend.utils.URLUtils.makeAbsolute(m.getHomeTeamLogoUrl());
        String resolvedAwayLogo = (m.getAwayTeamId() != null && publicTeamLogos.containsKey(m.getAwayTeamId()))
                ? publicTeamLogos.get(m.getAwayTeamId())
                : com.athleticaos.backend.utils.URLUtils.makeAbsolute(m.getAwayTeamLogoUrl());

        return PublicMatchDetailResponse.builder()
                .matchNumber(m.getMatchNumber())
                .fixtureRef(m.getFixtureRef())
                .hasMultipleVenues(multipleVenues)
                .id(m.getId())
                .code(m.getMatchCode())
                .homeTeamName(m.getHomeTeamName())
                .awayTeamName(m.getAwayTeamName())
                .homeTeamLogoUrl(resolvedHomeLogo)
                .awayTeamLogoUrl(resolvedAwayLogo)
                .homeTeamShortName(m.getHomeTeamShortName())
                .awayTeamShortName(m.getAwayTeamShortName())
                .homeScore(m.getHomeScore())
                .awayScore(m.getAwayScore())
                // How a level knockout was decided, so the match page can say "win on drop
                // kicks" etc.
                .homeTeamId(m.getHomeTeamId())
                .awayTeamId(m.getAwayTeamId())
                .winnerTeamId(m.getWinnerTeamId())
                .decidedBy(m.getDecidedBy())
                .dropKicksHome(m.getDropKicksHome())
                .dropKicksAway(m.getDropKicksAway())
                .matchDate(m.getMatchDate())
                .officials(matchOfficialRepository.findByMatchId(m.getId()).stream()
                        .map(mo -> {
                            String name = "Unknown";
                            if (mo.getOfficial() != null) {
                                if (mo.getOfficial().getPerson() != null) {
                                    name = mo.getOfficial().getPerson().getFirstName() + " "
                                            + mo.getOfficial().getPerson().getLastName();
                                } else if (mo.getOfficial().getUser() != null) {
                                    name = mo.getOfficial().getUser().getFirstName() + " "
                                            + mo.getOfficial().getUser().getLastName();
                                }
                            }
                            return com.athleticaos.backend.dtos.official.MatchOfficialDTO.builder()
                                    .id(mo.getId())
                                    .officialName(name)
                                    .assignedRole(mo.getAssignedRole())
                                    .officialRoleName(
                                            mo.getOfficialRole() != null ? mo.getOfficialRole().getName() : null)
                                    .isConfirmed(mo.isConfirmed())
                                    .build();
                        })
                        .collect(Collectors.toList()))
                .matchTime(m.getKickOffTime())
                .matchTime(m.getKickOffTime())
                .venue(m.getVenue())
                .status(m.getStatus())
                .stage(m.getPhase())
                .events(events)
                .homeStats(homeStats)
                .awayStats(awayStats)
                .organiserBranding(branding)
                .livestreams(livestreams)
                .tournamentId(m.getTournamentId())
                .tournamentSlug(m.getTournamentSlug())
                // Populate format fields using tournament match logic
                .matchDuration(getMatchDuration(m.getTournamentId(),
                        m.getStage() != null ? m.getStage().getCategoryId() : null))
                .isOneWayMatch(getIsOneWayMatch(m.getTournamentId(),
                        m.getStage() != null ? m.getStage().getCategoryId() : null))
                .build();
    }

    private Integer getMatchDuration(UUID tournamentId, UUID categoryId) {
        if (tournamentId == null)
            return 80;
        try {
            com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO config = tournamentService
                    .getFormatConfig(tournamentId, categoryId);
            return config != null ? config.getMatchDurationMinutes() : 80;
        } catch (Exception e) {
            return 80; // default
        }
    }

    private boolean getIsOneWayMatch(UUID tournamentId, UUID categoryId) {
        if (tournamentId == null)
            return false;
        try {
            com.athleticaos.backend.dtos.tournament.TournamentFormatConfigDTO config = tournamentService
                    .getFormatConfig(tournamentId, categoryId);
            return config != null && Boolean.TRUE.equals(config.getIsOneWayMatch());
        } catch (Exception e) {
            return false;
        }
    }

    private PublicTournamentStatsResponse mapToPublicStats(
            com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse leaderboard,
            com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse summary) {
        List<PublicPlayerStatEntry> topScorers = leaderboard.topPlayers().stream()
                .map(p -> PublicPlayerStatEntry.builder()
                        .playerId(p.playerId())
                        .name(p.firstName() + " " + p.lastName())
                        .teamName(p.teamName())
                        .tries(p.tries())
                        .conversions(p.conversions())
                        .penalties(p.penalties())
                        .dropGoals(p.dropGoals())
                        .totalPoints(p.totalPoints())
                        .yellowCards(p.yellowCards())
                        .redCards(p.redCards())
                        .build())
                .collect(Collectors.toList());

        List<PublicPlayerStatEntry> topOffenders = leaderboard.topOffenders().stream()
                .map(p -> PublicPlayerStatEntry.builder()
                        .playerId(p.playerId())
                        .name(p.firstName() + " " + p.lastName())
                        .teamName(p.teamName())
                        .tries(p.tries())
                        .conversions(p.conversions())
                        .penalties(p.penalties())
                        .dropGoals(p.dropGoals())
                        .totalPoints(p.totalPoints())
                        .yellowCards(p.yellowCards())
                        .redCards(p.redCards())
                        .build())
                .collect(Collectors.toList());

        List<PublicTeamStatEntry> topTeams = leaderboard.topTeams().stream()
                .map(t -> PublicTeamStatEntry.builder()
                        .teamId(t.teamId())
                        .teamName(t.teamName())
                        .organisationName(t.organisationName())
                        .wins(t.wins())
                        .triesScored(t.triesScored())
                        .tablePoints(t.tablePoints())
                        .build())
                .collect(Collectors.toList());

        List<PublicPlayerStatEntry> topTryScorers = leaderboard.topTryScorers().stream()
                .map(p -> PublicPlayerStatEntry.builder()
                        .playerId(p.playerId())
                        .name(p.firstName() + " " + p.lastName())
                        .teamName(p.teamName())
                        .tries(p.tries())
                        .conversions(p.conversions())
                        .penalties(p.penalties())
                        .dropGoals(p.dropGoals())
                        .totalPoints(p.totalPoints())
                        .yellowCards(p.yellowCards())
                        .redCards(p.redCards())
                        .build())
                .collect(Collectors.toList());

        return PublicTournamentStatsResponse.builder()
                .topScorers(topScorers)
                .topOffenders(topOffenders)
                .topTeams(topTeams)
                .topTryScorers(topTryScorers)
                .totalMatches(summary.totalMatches())
                .totalTries(summary.totalTries())
                .totalConversions(summary.totalConversions())
                .totalPenalties(summary.totalPenalties())
                .totalYellowCards(summary.totalYellowCards())
                .totalRedCards(summary.totalRedCards())
                .totalDoubleYellowRedCards(summary.totalDoubleYellowRedCards())
                .totalStraightRedCards(summary.totalStraightRedCards())
                .totalPoints(summary.totalPoints())
                .build();
    }
}
