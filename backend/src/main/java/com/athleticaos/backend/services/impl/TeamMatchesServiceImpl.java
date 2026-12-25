package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.config.DateTimeConfig;
import com.athleticaos.backend.dtos.public_api.PublicMatchFeedItemResponse;
import com.athleticaos.backend.dtos.public_api.TeamMatchCounts;
import com.athleticaos.backend.dtos.public_api.TeamMatchesPageResponse;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentVenue;
import com.athleticaos.backend.mappers.PublicMatchMapper;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.TeamMatchesService;
import com.athleticaos.backend.services.TeamService;
import com.athleticaos.backend.services.fixture.FixtureMatchRow;
import com.athleticaos.backend.services.fixture.FixtureReferenceCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TeamMatchesServiceImpl implements TeamMatchesService {

    static final int DEFAULT_PAGE_SIZE = 10;
    static final int MAX_PAGE_SIZE = 50;
    private static final String VIEW_UPCOMING = "upcoming";
    private static final String VIEW_RESULTS = "results";
    private static final Set<UUID> EMPTY_DRAFT_SENTINEL = Set.of(new UUID(0L, 0L));

    private final TeamService teamService;
    private final AccessScopeService accessScopeService;
    private final MatchRepository matchRepository;
    private final TournamentVenueRepository venueRepository;
    private final PublicMatchMapper publicMatchMapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public TeamMatchesPageResponse getPublicTeamMatches(
            String idOrSlug,
            String view,
            UUID tournamentId,
            int page,
            Integer size) {
        String requestedView = parseView(view);
        TeamResponse team = fetchPublicTeam(idOrSlug);
        Pageable pageable = toPageable(page, size);

        Clock klClock = clock.withZone(DateTimeConfig.MALAYSIA_ZONE);
        LocalDate today = LocalDate.now(klClock);
        LocalTime nowTime = LocalTime.now(klClock);
        LocalDate liveFrom = today.minusDays(1);

        TeamMatchCounts counts = safeCounts(
                matchRepository.countTeamMatchesPublic(team.getId(), liveFrom, today, nowTime, tournamentId));
        String resolvedView = resolveView(requestedView, counts);

        Page<Match> pageResult = VIEW_UPCOMING.equals(resolvedView)
                ? matchRepository.findTeamMatchesUpcomingPublic(team.getId(), liveFrom, today, nowTime, tournamentId, pageable)
                : matchRepository.findTeamMatchesResultsPublic(team.getId(), tournamentId, pageable);

        return buildResponse(pageResult, resolvedView, counts, false);
    }

    @Override
    @Transactional(readOnly = true)
    public TeamMatchesPageResponse getAdminTeamMatches(
            UUID teamId,
            String view,
            UUID tournamentId,
            int page,
            Integer size) {
        String requestedView = parseView(view);
        TeamResponse team = teamService.getTeamByIdInScope(teamId);
        Pageable pageable = toPageable(page, size);

        Clock klClock = clock.withZone(DateTimeConfig.MALAYSIA_ZONE);
        LocalDate today = LocalDate.now(klClock);
        LocalTime nowTime = LocalTime.now(klClock);
        LocalDate liveFrom = today.minusDays(1);

        Set<UUID> draftTournamentIds = accessScopeService.getOrganiserOrAssignedTournamentIds();
        boolean includeAllDrafts = draftTournamentIds == null;
        boolean hasDraftTournamentIds = !includeAllDrafts && !draftTournamentIds.isEmpty();
        Collection<UUID> queryDraftIds = hasDraftTournamentIds ? draftTournamentIds : EMPTY_DRAFT_SENTINEL;

        TeamMatchCounts counts = safeCounts(
                matchRepository.countTeamMatchesAdmin(
                        team.getId(), liveFrom, today, nowTime, tournamentId,
                        includeAllDrafts, hasDraftTournamentIds, queryDraftIds));
        String resolvedView = resolveView(requestedView, counts);

        Page<Match> pageResult = VIEW_UPCOMING.equals(resolvedView)
                ? matchRepository.findTeamMatchesUpcomingAdmin(
                        team.getId(), liveFrom, today, nowTime, tournamentId,
                        includeAllDrafts, hasDraftTournamentIds, queryDraftIds, pageable)
                : matchRepository.findTeamMatchesResultsAdmin(
                        team.getId(), tournamentId,
                        includeAllDrafts, hasDraftTournamentIds, queryDraftIds, pageable);

        return buildResponse(pageResult, resolvedView, counts, true);
    }

    private TeamResponse fetchPublicTeam(String idOrSlug) {
        try {
            UUID uuid = UUID.fromString(idOrSlug);
            return teamService.getTeamById(uuid);
        } catch (IllegalArgumentException e) {
            return teamService.getTeamBySlug(idOrSlug);
        }
    }

    private static String parseView(String rawView) {
        if (rawView == null || rawView.isBlank()) {
            return null;
        }
        String normalized = rawView.trim().toLowerCase(Locale.ROOT);
        if (!VIEW_UPCOMING.equals(normalized) && !VIEW_RESULTS.equals(normalized)) {
            throw new IllegalArgumentException("Invalid view: must be upcoming or results");
        }
        return normalized;
    }

    private static String resolveView(String requestedView, TeamMatchCounts counts) {
        if (requestedView != null) {
            return requestedView;
        }
        return counts.upcoming() > 0 ? VIEW_UPCOMING : VIEW_RESULTS;
    }

    private static Pageable toPageable(int page, Integer size) {
        int safePage = Math.max(0, page);
        int safeSize = size == null ? DEFAULT_PAGE_SIZE : Math.max(1, Math.min(MAX_PAGE_SIZE, size));
        return PageRequest.of(safePage, safeSize);
    }

    private static TeamMatchCounts safeCounts(TeamMatchCounts counts) {
        return counts != null ? counts : new TeamMatchCounts(0L, 0L);
    }

    private TeamMatchesPageResponse buildResponse(
            Page<Match> pageResult,
            String resolvedView,
            TeamMatchCounts counts,
            boolean includeTournamentPublished) {
        List<Match> pageMatches = pageResult.getContent();
        Map<UUID, String> fixtureRefs = computeFixtureRefsForMatches(pageMatches);

        List<PublicMatchFeedItemResponse> items = pageMatches.stream()
                .map(m -> {
                    Boolean published = includeTournamentPublished && m.getTournament() != null
                            ? m.getTournament().isPublished()
                            : null;
                    return publicMatchMapper.toFeedItem(m, fixtureRefs.get(m.getId()), published);
                })
                .toList();

        return new TeamMatchesPageResponse(
                items,
                resolvedView,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages(),
                pageResult.hasNext(),
                counts
        );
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
}
