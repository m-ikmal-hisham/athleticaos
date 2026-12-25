package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchHistoryItemResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.dtos.public_api.PlayerTournamentSummaryResponse;
import com.athleticaos.backend.dtos.stats.PlayerCareerEventRow;
import com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow;
import com.athleticaos.backend.dtos.stats.PlayerMatchEventRow;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentFormatConfig;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentFormatConfigRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import com.athleticaos.backend.services.PublicLogoUrlResolver;
import com.athleticaos.backend.services.fixture.FixtureMatchRow;
import com.athleticaos.backend.services.fixture.FixtureReferenceCalculator;
import com.athleticaos.backend.services.stats.PlayerStatsCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PlayerMatchesServiceImpl implements PlayerMatchesService {

    static final int DEFAULT_PAGE_SIZE = 10;
    static final int MAX_PAGE_SIZE = 50;
    private static final Set<UUID> EMPTY_DRAFT_SENTINEL = Set.of(new UUID(0L, 0L));

    private final PlayerService playerService;
    private final AccessScopeService accessScopeService;
    private final MatchLineupRepository matchLineupRepository;
    private final MatchEventRepository matchEventRepository;
    private final MatchRepository matchRepository;
    private final TournamentVenueRepository venueRepository;
    private final TournamentFormatConfigRepository formatConfigRepository;
    private final PublicLogoUrlResolver publicLogoUrlResolver;

    @Override
    @Transactional(readOnly = true)
    public PlayerMatchesPageResponse getPublicPlayerMatches(
            String idOrSlug,
            UUID tournamentId,
            int page,
            Integer size) {
        PlayerResponse player = fetchPublicPlayer(idOrSlug);
        Pageable pageable = toPageable(page, size);

        Page<MatchLineup> pageResult = matchLineupRepository.findPlayerMatchHistoryPublic(
                player.id(), tournamentId, pageable);
        List<PlayerCareerLineupRow> careerLineups = matchLineupRepository.findCareerLineupsPublic(player.id());
        List<PlayerCareerEventRow> careerEvents = matchEventRepository.findCareerEventsPublic(player.id());

        return buildResponse(player.id(), pageResult, careerLineups, careerEvents, false);
    }

    @Override
    @Transactional(readOnly = true)
    public PlayerMatchesPageResponse getAdminPlayerMatches(
            UUID playerId,
            UUID tournamentId,
            int page,
            Integer size) {
        PlayerResponse player = playerService.getPlayerInScope(playerId.toString());
        Pageable pageable = toPageable(page, size);

        Set<UUID> draftTournamentIds = accessScopeService.getOrganiserOrAssignedTournamentIds();
        boolean includeAllDrafts = draftTournamentIds == null;
        boolean hasDraftTournamentIds = !includeAllDrafts && !draftTournamentIds.isEmpty();
        Collection<UUID> queryDraftIds = hasDraftTournamentIds ? draftTournamentIds : EMPTY_DRAFT_SENTINEL;

        Page<MatchLineup> pageResult = matchLineupRepository.findPlayerMatchHistoryAdmin(
                player.id(), tournamentId, includeAllDrafts, hasDraftTournamentIds, queryDraftIds, pageable);
        List<PlayerCareerLineupRow> careerLineups = matchLineupRepository.findCareerLineupsAdmin(
                player.id(), includeAllDrafts, hasDraftTournamentIds, queryDraftIds);
        List<PlayerCareerEventRow> careerEvents = matchEventRepository.findCareerEventsAdmin(
                player.id(), includeAllDrafts, hasDraftTournamentIds, queryDraftIds);

        return buildResponse(player.id(), pageResult, careerLineups, careerEvents, true);
    }

    private PlayerResponse fetchPublicPlayer(String idOrSlug) {
        try {
            UUID uuid = UUID.fromString(idOrSlug);
            return playerService.getPlayerById(uuid);
        } catch (IllegalArgumentException e) {
            return playerService.getPlayerBySlug(idOrSlug);
        }
    }

    private static Pageable toPageable(int page, Integer size) {
        int safePage = Math.max(0, page);
        int safeSize = size == null ? DEFAULT_PAGE_SIZE : Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        return PageRequest.of(safePage, safeSize);
    }

    private PlayerMatchesPageResponse buildResponse(
            UUID playerId,
            Page<MatchLineup> pageResult,
            List<PlayerCareerLineupRow> careerLineups,
            List<PlayerCareerEventRow> careerEvents,
            boolean includeTournamentPublished) {
        List<MatchLineup> pageLineups = pageResult.getContent();
        List<PlayerCareerLineupRow> safeCareer = careerLineups != null ? careerLineups : List.of();
        List<PlayerCareerEventRow> safeCareerEvents = careerEvents != null ? careerEvents : List.of();

        Set<UUID> allMatchIds = new HashSet<>();
        Set<UUID> allTournamentIds = new HashSet<>();
        for (PlayerCareerLineupRow row : safeCareer) {
            if (row.matchId() != null) {
                allMatchIds.add(row.matchId());
            }
            if (row.tournamentId() != null) {
                allTournamentIds.add(row.tournamentId());
            }
        }
        for (MatchLineup lineup : pageLineups) {
            if (lineup.getMatch() != null) {
                allMatchIds.add(lineup.getMatch().getId());
                if (lineup.getMatch().getTournament() != null && lineup.getMatch().getTournament().getId() != null) {
                    allTournamentIds.add(lineup.getMatch().getTournament().getId());
                }
            }
        }

        Map<UUID, List<PlayerMatchEventRow>> eventsByMatch = Collections.emptyMap();
        if (!allMatchIds.isEmpty()) {
            List<PlayerMatchEventRow> eventRows = matchEventRepository.findPlayerEventRowsByMatchIdIn(
                    playerId, allMatchIds);
            if (eventRows != null && !eventRows.isEmpty()) {
                eventsByMatch = eventRows.stream()
                        .filter(e -> e.matchId() != null)
                        .collect(Collectors.groupingBy(PlayerMatchEventRow::matchId));
            }
        }

        Map<UUID, List<TournamentFormatConfig>> configsByTournament = Collections.emptyMap();
        if (!allTournamentIds.isEmpty()) {
            List<TournamentFormatConfig> configs = formatConfigRepository.findByTournamentIdIn(allTournamentIds);
            if (configs != null && !configs.isEmpty()) {
                configsByTournament = configs.stream()
                        .filter(c -> c.getTournament() != null && c.getTournament().getId() != null)
                        .collect(Collectors.groupingBy(c -> c.getTournament().getId()));
            }
        }

        List<PlayerTournamentSummaryResponse> summary = buildSummary(
                playerId, safeCareer, safeCareerEvents, eventsByMatch, configsByTournament, includeTournamentPublished);

        List<Match> pageMatches = pageLineups.stream()
                .map(MatchLineup::getMatch)
                .filter(Objects::nonNull)
                .toList();
        Map<UUID, String> fixtureRefs = computeFixtureRefsForMatches(pageMatches);

        final Map<UUID, List<PlayerMatchEventRow>> finalEventsByMatch = eventsByMatch;
        final Map<UUID, List<TournamentFormatConfig>> finalConfigsByTournament = configsByTournament;

        List<PlayerMatchHistoryItemResponse> items = pageLineups.stream()
                .map(lineup -> toItem(
                        playerId,
                        lineup,
                        finalEventsByMatch.getOrDefault(lineup.getMatch().getId(), List.of()),
                        finalConfigsByTournament,
                        fixtureRefs.get(lineup.getMatch().getId()),
                        includeTournamentPublished))
                .toList();

        return new PlayerMatchesPageResponse(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages(),
                pageResult.hasNext(),
                summary
        );
    }

    private List<PlayerTournamentSummaryResponse> buildSummary(
            UUID playerId,
            List<PlayerCareerLineupRow> careerLineups,
            List<PlayerCareerEventRow> careerEvents,
            Map<UUID, List<PlayerMatchEventRow>> eventsByMatch,
            Map<UUID, List<TournamentFormatConfig>> configsByTournament,
            boolean includeTournamentPublished) {
        if (careerLineups.isEmpty() && careerEvents.isEmpty()) {
            return List.of();
        }

        Map<UUID, TournamentSummaryAccumulator> byTournament = new LinkedHashMap<>();

        // 1. Lineup pass: appearances, minutes, and match date bounds
        for (PlayerCareerLineupRow row : careerLineups) {
            if (row.tournamentId() == null) {
                continue;
            }
            TournamentSummaryAccumulator acc = byTournament.computeIfAbsent(
                    row.tournamentId(),
                    id -> new TournamentSummaryAccumulator(
                            id, row.tournamentName(), row.tournamentSlug(), row.tournamentPublished()));

            acc.recordDate(row.matchDate());

            List<PlayerMatchEventRow> matchEvents = eventsByMatch.getOrDefault(row.matchId(), List.of());
            LineupRole effectiveRole = PlayerStatsCalculator.effectiveRole(row.role(), row.isStarter());
            int duration = PlayerStatsCalculator.resolveMatchDurationMinutes(
                    row.tournamentId(), row.categoryId(), configsByTournament);
            boolean tookPart = PlayerStatsCalculator.tookPart(
                    row.matchStatus(), row.resultType(), playerId, effectiveRole, matchEvents);
            int minutes = PlayerStatsCalculator.calculateMinutesPlayed(
                    row.matchStatus(), row.resultType(), playerId, effectiveRole, matchEvents, duration);

            if (tookPart) {
                acc.appearances++;
            }
            acc.minutes += minutes;
        }

        // 2. Career event pass: tries, points, yellow/red across ALL visible matches
        //    (even matches where the player has no lineup row), matching computePlayerStats
        for (PlayerCareerEventRow event : careerEvents) {
            if (event.tournamentId() == null) {
                continue;
            }
            TournamentSummaryAccumulator acc = byTournament.computeIfAbsent(
                    event.tournamentId(),
                    id -> new TournamentSummaryAccumulator(
                            id, event.tournamentName(), event.tournamentSlug(), event.tournamentPublished()));

            acc.recordDate(event.matchDate());

            if (PlayerStatsCalculator.isTryEvent(event.eventType())) {
                acc.tries++;
            }
            acc.points += PlayerStatsCalculator.pointsForEventType(event.eventType());
            if (event.eventType() == MatchEventType.YELLOW_CARD) {
                acc.yellowCards++;
            } else if (event.eventType() == MatchEventType.RED_CARD) {
                acc.redCards++;
            }
        }

        List<TournamentSummaryAccumulator> sorted = new ArrayList<>(byTournament.values());
        sorted.sort(Comparator
                .comparing((TournamentSummaryAccumulator a) -> a.lastMatchDate, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(a -> a.tournamentId, Comparator.reverseOrder()));

        return sorted.stream()
                .map(a -> new PlayerTournamentSummaryResponse(
                        a.tournamentId,
                        a.name,
                        a.slug,
                        a.firstMatchDate,
                        a.lastMatchDate,
                        a.appearances,
                        a.tries,
                        a.points,
                        a.minutes,
                        a.yellowCards,
                        a.redCards,
                        includeTournamentPublished ? a.published : null
                ))
                .toList();
    }

    private PlayerMatchHistoryItemResponse toItem(
            UUID playerId,
            MatchLineup lineup,
            List<PlayerMatchEventRow> matchEvents,
            Map<UUID, List<TournamentFormatConfig>> configsByTournament,
            String fixtureRef,
            boolean includeTournamentPublished) {
        Match match = lineup.getMatch();
        Team playerTeam = lineup.getTeam();
        UUID playerTeamId = playerTeam != null ? playerTeam.getId() : null;

        UUID homeTeamId = match.getHomeTeam() != null ? match.getHomeTeam().getId() : null;
        UUID awayTeamId = match.getAwayTeam() != null ? match.getAwayTeam().getId() : null;
        boolean isHome = playerTeamId != null && playerTeamId.equals(homeTeamId);
        boolean isAway = playerTeamId != null && playerTeamId.equals(awayTeamId);

        PlayerMatchHistoryItemResponse.TeamRef teamRef = toTeamRef(playerTeam, null);
        PlayerMatchHistoryItemResponse.TeamRef opponentRef = null;
        if (isHome) {
            opponentRef = toTeamRef(match.getAwayTeam(), match.getAwayTeamPlaceholder());
        } else if (isAway) {
            opponentRef = toTeamRef(match.getHomeTeam(), match.getHomeTeamPlaceholder());
        }

        Integer scoreFor = null;
        Integer scoreAgainst = null;
        if ((isHome || isAway) && match.getHomeScore() != null && match.getAwayScore() != null) {
            scoreFor = isHome ? match.getHomeScore() : match.getAwayScore();
            scoreAgainst = isHome ? match.getAwayScore() : match.getHomeScore();
        }

        String outcome = PlayerStatsCalculator.resolveOutcome(match, playerTeamId);

        int tries = 0;
        int points = 0;
        int yellowCards = 0;
        int redCards = 0;
        for (PlayerMatchEventRow event : matchEvents) {
            if (!playerId.equals(event.playerId())) {
                continue;
            }
            if (PlayerStatsCalculator.isTryEvent(event.eventType())) {
                tries++;
            }
            points += PlayerStatsCalculator.pointsForEventType(event.eventType());
            if (event.eventType() == MatchEventType.YELLOW_CARD) {
                yellowCards++;
            } else if (event.eventType() == MatchEventType.RED_CARD) {
                redCards++;
            }
        }

        UUID tournamentId = match.getTournament() != null ? match.getTournament().getId() : null;
        UUID categoryId = (match.getStage() != null && match.getStage().getCategory() != null)
                ? match.getStage().getCategory().getId()
                : (match.getCategory() != null ? match.getCategory().getId() : null);

        LineupRole effectiveRole = PlayerStatsCalculator.effectiveRole(lineup.getRole(), lineup.isStarter());
        int duration = PlayerStatsCalculator.resolveMatchDurationMinutes(tournamentId, categoryId, configsByTournament);
        int minutes = PlayerStatsCalculator.calculateMinutesPlayed(
                match.getStatus(), match.getResultType(), playerId, effectiveRole, matchEvents, duration);
        boolean didNotPlay = PlayerStatsCalculator.isDidNotPlay(
                match.getStatus(), match.getResultType(), playerId, effectiveRole, matchEvents);

        PlayerMatchHistoryItemResponse.TournamentRef tournamentRef = null;
        Boolean tournamentPublished = null;
        if (match.getTournament() != null) {
            tournamentRef = new PlayerMatchHistoryItemResponse.TournamentRef(
                    match.getTournament().getId(),
                    match.getTournament().getName(),
                    match.getTournament().getSlug()
            );
            if (includeTournamentPublished) {
                tournamentPublished = match.getTournament().isPublished();
            }
        }

        return new PlayerMatchHistoryItemResponse(
                match.getId(),
                match.getMatchDate(),
                match.getKickOffTime(),
                match.getStatus() != null ? match.getStatus().name() : null,
                match.getResultType() != null ? match.getResultType().name() : null,
                match.getDecidedBy(),
                teamRef,
                opponentRef,
                scoreFor,
                scoreAgainst,
                outcome,
                tries,
                points,
                yellowCards,
                redCards,
                minutes,
                effectiveRole.name(),
                didNotPlay,
                tournamentRef,
                buildStageLabel(match),
                fixtureRef,
                tournamentPublished
        );
    }

    private PlayerMatchHistoryItemResponse.TeamRef toTeamRef(Team team, String placeholder) {
        if (team != null) {
            var org = team.getOrganisation();
            String logoUrl = publicLogoUrlResolver.resolveTeamOrOrg(
                    team.getId(),
                    team.getLogoUrl(),
                    org != null ? org.getId() : null,
                    org != null ? org.getLogoUrl() : null);
            return new PlayerMatchHistoryItemResponse.TeamRef(
                    team.getId(),
                    team.getName(),
                    team.getShortName(),
                    logoUrl
            );
        }
        String fallbackName = (placeholder != null && !placeholder.isBlank()) ? placeholder : "TBD";
        return new PlayerMatchHistoryItemResponse.TeamRef(null, fallbackName, null, null);
    }

    private static String buildStageLabel(Match match) {
        String stageName = match.getStage() != null ? match.getStage().getName() : match.getPhase();
        String categoryName = null;
        if (match.getStage() != null && match.getStage().getCategory() != null) {
            categoryName = match.getStage().getCategory().getName();
        } else if (match.getCategory() != null) {
            categoryName = match.getCategory().getName();
        }

        boolean hasStage = stageName != null && !stageName.isBlank();
        boolean hasCategory = categoryName != null && !categoryName.isBlank();

        if (hasCategory && hasStage) {
            if (stageName.toLowerCase().contains(categoryName.toLowerCase())) {
                return stageName.trim();
            }
            return categoryName.trim() + " · " + stageName.trim();
        }
        if (hasStage) {
            return stageName.trim();
        }
        if (hasCategory) {
            return categoryName.trim();
        }
        return null;
    }

    private Map<UUID, String> computeFixtureRefsForMatches(List<Match> pageMatches) {
        if (pageMatches == null || pageMatches.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<UUID> tournamentIds = pageMatches.stream()
                .map(Match::getTournament)
                .filter(Objects::nonNull)
                .map(Tournament::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (tournamentIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<FixtureMatchRow> allRows = matchRepository.findFixtureRowsByTournamentIdIn(tournamentIds);
        if (allRows == null || allRows.isEmpty()) {
            return Collections.emptyMap();
        }
        List<TournamentVenue> allVenues = venueRepository
                .findByTournamentIdInAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentIds);
        if (allVenues == null || allVenues.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<UUID, List<FixtureMatchRow>> rowsByTournament = allRows.stream()
                .filter(r -> r != null && r.tournamentId() != null)
                .collect(Collectors.groupingBy(FixtureMatchRow::tournamentId));
        Map<UUID, List<TournamentVenue>> venuesByTournament = allVenues.stream()
                .filter(v -> v != null && v.getTournament() != null && v.getTournament().getId() != null)
                .collect(Collectors.groupingBy(v -> v.getTournament().getId()));

        Map<UUID, String> refs = new HashMap<>();
        for (Map.Entry<UUID, List<FixtureMatchRow>> entry : rowsByTournament.entrySet()) {
            List<FixtureMatchRow> rows = entry.getValue();
            List<TournamentVenue> venues = venuesByTournament.get(entry.getKey());
            if (venues == null || venues.isEmpty()) {
                continue;
            }
            LocalDate startDate = rows.get(0).tournamentStartDate();
            refs.putAll(FixtureReferenceCalculator.calculateFromRows(startDate, rows, venues));
        }
        return refs;
    }

    private static final class TournamentSummaryAccumulator {
        final UUID tournamentId;
        final String name;
        final String slug;
        final boolean published;
        LocalDate firstMatchDate;
        LocalDate lastMatchDate;
        int appearances;
        int tries;
        int points;
        int minutes;
        int yellowCards;
        int redCards;

        TournamentSummaryAccumulator(UUID tournamentId, String name, String slug, boolean published) {
            this.tournamentId = tournamentId;
            this.name = name;
            this.slug = slug;
            this.published = published;
        }

        void recordDate(LocalDate date) {
            if (date == null) {
                return;
            }
            if (firstMatchDate == null || date.isBefore(firstMatchDate)) {
                firstMatchDate = date;
            }
            if (lastMatchDate == null || date.isAfter(lastMatchDate)) {
                lastMatchDate = date;
            }
        }
    }
}
