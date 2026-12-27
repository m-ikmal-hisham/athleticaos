package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.stats.PlayerStatsResponse;
import com.athleticaos.backend.dtos.stats.TeamStatsResponse;
import com.athleticaos.backend.dtos.stats.TournamentStatsSummaryResponse;
import com.athleticaos.backend.dtos.stats.leaderboard.PlayerLeaderboardEntry;
import com.athleticaos.backend.dtos.stats.leaderboard.TeamLeaderboardEntry;
import com.athleticaos.backend.dtos.stats.leaderboard.TournamentLeaderboardResponse;
import com.athleticaos.backend.dtos.stats.PlayerMatchStatsDTO;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.standings.MatchPointsCalculator;
import com.athleticaos.backend.services.standings.MatchPointsResult;
import com.athleticaos.backend.services.standings.ScoringRules;
import com.athleticaos.backend.services.stats.PlayerStatsCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StatisticsServiceImpl implements StatisticsService {

        private final MatchRepository matchRepository;
        private final MatchEventRepository matchEventRepository;
        private final TournamentRepository tournamentRepository;
        private final com.athleticaos.backend.repositories.MatchLineupRepository matchLineupRepository;
        private final com.athleticaos.backend.repositories.TournamentFormatConfigRepository formatConfigRepository;
        private final com.athleticaos.backend.repositories.TeamRepository teamRepository;

        @Override
        public TournamentStatsSummaryResponse getTournamentSummary(UUID tournamentId, UUID categoryId) {
                Tournament tournament = tournamentRepository
                                .findById(java.util.Objects.requireNonNull(tournamentId,
                                                "Tournament ID must not be null"))
                                .orElseThrow(() -> new RuntimeException("Tournament not found"));

                // Efficiently count matches via SQL
                int totalMatches = (int) matchRepository.countMatchesByTournamentId(tournamentId, categoryId,
                                categoryId == null);
                int completedMatches = (int) matchRepository.countCompletedMatchesByTournamentId(tournamentId,
                                categoryId, categoryId == null);

                // Efficiently count events via SQL
                int totalTries = (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                MatchEventType.TRY, categoryId, categoryId == null)
                                + (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                                MatchEventType.SUPER_TRY, categoryId, categoryId == null);
                int totalYellowCards = (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                MatchEventType.YELLOW_CARD, categoryId, categoryId == null);
                int totalRedCards = (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                MatchEventType.RED_CARD, categoryId, categoryId == null);
                int totalDoubleYellowRedCards = (int) matchEventRepository.countDoubleYellowRedCardsByTournamentId(
                                tournamentId, categoryId, categoryId == null);
                int totalStraightRedCards = Math.max(0, totalRedCards - totalDoubleYellowRedCards);
                int totalConversions = (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                MatchEventType.CONVERSION, categoryId, categoryId == null);
                int totalPenalties = (int) matchEventRepository.countByTournamentIdAndEventType(tournamentId,
                                MatchEventType.PENALTY, categoryId, categoryId == null);

                // Efficiently sum points via SQL
                int totalPoints = (int) matchEventRepository.sumPointsByTournamentId(tournamentId, categoryId,
                                categoryId == null);

                // Efficiently count active participants via SQL
                long activeTeams = matchRepository.countActiveTeamsByTournamentId(tournamentId, categoryId,
                                categoryId == null);
                long activePlayers = matchLineupRepository.countDistinctPlayersByTournamentId(tournamentId, categoryId,
                                categoryId == null);

                return new TournamentStatsSummaryResponse(
                                tournament.getId(),
                                tournament.getName(),
                                totalMatches,
                                completedMatches,
                                totalTries,
                                totalPoints,
                                totalYellowCards,
                                totalRedCards,
                                totalDoubleYellowRedCards,
                                totalStraightRedCards,
                                totalConversions,
                                totalPenalties,
                                activeTeams,
                                activePlayers,
                                totalPoints);
        }

        private record TournamentPlayerStatRow(
                        Player player,
                        String teamName,
                        int matchesPlayed,
                        int tries,
                        int conversions,
                        int penalties,
                        int dropGoals,
                        int yellowCards,
                        int redCards,
                        int totalPoints) {
        }

        private List<TournamentPlayerStatRow> computeTournamentPlayerStatRows(UUID tournamentId, UUID categoryId) {
                java.util.Objects.requireNonNull(tournamentId, "Tournament ID must not be null");
                List<MatchEvent> events = matchEventRepository.findByMatch_Tournament_Id(tournamentId);
                List<com.athleticaos.backend.entities.MatchLineup> lineups = matchLineupRepository
                                .findByMatch_Tournament_Id(tournamentId);

                // Filter by category
                if (categoryId != null) {
                        events = events.stream()
                                        .filter(e -> e.getMatch().getStage() != null &&
                                                        e.getMatch().getStage().getCategory() != null &&
                                                        e.getMatch().getStage().getCategory().getId()
                                                                        .equals(categoryId))
                                        .collect(Collectors.toList());

                        lineups = lineups.stream()
                                        .filter(l -> l.getMatch().getStage() != null &&
                                                        l.getMatch().getStage().getCategory() != null &&
                                                        l.getMatch().getStage().getCategory().getId()
                                                                        .equals(categoryId))
                                        .collect(Collectors.toList());
                }

                // Collect all unique player IDs involved in the tournament (via events or lineups)
                Set<UUID> playerIds = new HashSet<>();
                events.stream().filter(e -> e.getPlayer() != null).forEach(e -> playerIds.add(e.getPlayer().getId()));
                lineups.forEach(l -> playerIds.add(l.getPlayer().getId()));

                Map<UUID, List<MatchEvent>> eventsByPlayer = events.stream()
                                .filter(e -> e.getPlayer() != null)
                                .collect(Collectors.groupingBy(e -> e.getPlayer().getId()));

                Map<UUID, Long> matchesPlayedByPlayer = lineups.stream()
                                .filter(l -> l.getMatch() != null
                                                && PlayerStatsCalculator.hasMatchStarted(l.getMatch().getStatus())
                                                && !PlayerStatsCalculator.isUnplayedResult(l.getMatch().getResultType()))
                                .filter(l -> l.getRole() == com.athleticaos.backend.enums.LineupRole.STARTER ||
                                                l.getRole() == com.athleticaos.backend.enums.LineupRole.BENCH)
                                .collect(Collectors.groupingBy(l -> l.getPlayer().getId(), Collectors.counting()));

                Map<UUID, Player> playerEntityMap = new HashMap<>();
                events.stream().filter(e -> e.getPlayer() != null)
                                .forEach(e -> playerEntityMap.putIfAbsent(e.getPlayer().getId(), e.getPlayer()));
                lineups.forEach(l -> playerEntityMap.putIfAbsent(l.getPlayer().getId(), l.getPlayer()));

                List<TournamentPlayerStatRow> rows = new ArrayList<>();
                for (UUID playerId : playerIds) {
                        Player player = playerEntityMap.get(playerId);
                        if (player == null)
                                continue;

                        List<MatchEvent> playerEvents = eventsByPlayer.getOrDefault(playerId, Collections.emptyList());
                        int matchesPlayed = matchesPlayedByPlayer.getOrDefault(playerId, 0L).intValue();

                        String teamName = null;
                        if (!playerEvents.isEmpty() && playerEvents.get(0).getTeam() != null) {
                                teamName = playerEvents.get(0).getTeam().getName();
                        } else {
                                teamName = lineups.stream()
                                                .filter(l -> l.getPlayer().getId().equals(playerId))
                                                .findFirst()
                                                .map(l -> l.getTeam().getName())
                                                .orElse(null);
                        }

                        int tries = countTries(playerEvents);
                        int conversions = countEvents(playerEvents, MatchEventType.CONVERSION);
                        int penalties = countEvents(playerEvents, MatchEventType.PENALTY);
                        int dropGoals = countEvents(playerEvents, MatchEventType.DROP_GOAL);
                        int yellowCards = countEvents(playerEvents, MatchEventType.YELLOW_CARD);
                        int redCards = countEvents(playerEvents, MatchEventType.RED_CARD);
                        int totalPoints = playerEvents.stream().mapToInt(this::getPointsForEvent).sum();

                        rows.add(new TournamentPlayerStatRow(
                                        player,
                                        teamName,
                                        matchesPlayed,
                                        tries,
                                        conversions,
                                        penalties,
                                        dropGoals,
                                        yellowCards,
                                        redCards,
                                        totalPoints));
                }
                return rows;
        }

        @Override
        public List<PlayerStatsResponse> getPlayerStatsForTournament(UUID tournamentId, UUID categoryId) {
                return computeTournamentPlayerStatRows(tournamentId, categoryId).stream()
                                .map(row -> new PlayerStatsResponse(
                                                row.player().getId(),
                                                row.player().getPerson().getFirstName(),
                                                row.player().getPerson().getLastName(),
                                                row.teamName(),
                                                row.matchesPlayed(),
                                                row.tries(),
                                                row.conversions(),
                                                row.penalties(),
                                                row.dropGoals(),
                                                row.yellowCards(),
                                                row.redCards(),
                                                row.totalPoints(),
                                                0, // totalMinutesPlayed not calculated for tournament summary view
                                                Collections.emptyList()))
                                .collect(Collectors.toList());
        }

        @Override
        public List<TeamStatsResponse> getTeamStatsForTournament(UUID tournamentId, UUID categoryId) {
                java.util.Objects.requireNonNull(tournamentId, "Tournament ID must not be null");
                List<Match> matches = matchRepository.findByTournamentId(tournamentId);

                ScoringRules globalRules = formatConfigRepository
                                .findByTournamentIdAndCategoryIsNull(tournamentId)
                                .map(ScoringRules::from)
                                .orElseGet(ScoringRules::defaults);

                Map<UUID, ScoringRules> rulesByCategory = new HashMap<>();

                List<Object[]> scoringStats = matchEventRepository.findScoringEventCountsByTournamentId(tournamentId);
                Map<UUID, Long> matchScoringEventCounts = new HashMap<>();
                Map<UUID, Map<UUID, Integer>> matchTeamTryCounts = new HashMap<>();
                for (Object[] row : scoringStats) {
                        UUID mId = (UUID) row[0];
                        UUID tId = (UUID) row[1];
                        int tries = row[2] != null ? ((Number) row[2]).intValue() : 0;
                        long scoringEvents = row[3] != null ? ((Number) row[3]).longValue() : 0L;
                        matchScoringEventCounts.merge(mId, scoringEvents, Long::sum);
                        matchTeamTryCounts.computeIfAbsent(mId, k -> new HashMap<>()).put(tId, tries);
                }

                // Filter matches
                if (categoryId != null) {
                        matches = matches.stream()
                                        .filter(m -> m.getStage() != null && m.getStage().getCategory() != null &&
                                                        m.getStage().getCategory().getId().equals(categoryId))
                                        .collect(Collectors.toList());
                }

                List<MatchEvent> events = matchEventRepository.findByMatch_Tournament_Id(tournamentId);
                // Filter events
                if (categoryId != null) {
                        Set<UUID> matchIds = matches.stream().map(m -> m.getId()).collect(Collectors.toSet());
                        events = events.stream()
                                        .filter(e -> matchIds.contains(e.getMatch().getId()))
                                        .collect(Collectors.toList());
                }

                // Identify all teams in the tournament from matches (filter out nulls)
                Set<Team> teams = new HashSet<>();
                matches.forEach(m -> {
                        if (m.getHomeTeam() != null)
                                teams.add(m.getHomeTeam());
                        if (m.getAwayTeam() != null)
                                teams.add(m.getAwayTeam());
                });

                List<TeamStatsResponse> stats = new ArrayList<>();

                for (Team team : teams) {
                        if (team == null)
                                continue; // Extra safety
                        UUID teamId = team.getId();

                        // Filter matches for this team (with null safety)
                        List<Match> teamMatches = matches.stream()
                                        .filter(m -> (m.getHomeTeam() != null && m.getHomeTeam().getId().equals(teamId))
                                                        || (m.getAwayTeam() != null
                                                                        && m.getAwayTeam().getId().equals(teamId)))
                                        .toList();

                        int matchesPlayed = teamMatches.size();
                        int wins = 0;
                        int draws = 0;
                        int losses = 0;
                        int pointsFor = 0;
                        int pointsAgainst = 0;
                        int tablePoints = 0;

                        for (Match m : teamMatches) {
                                if (m.getStatus() == MatchStatus.COMPLETED) {
                                        boolean isHome = m.getHomeTeam() != null
                                                        && m.getHomeTeam().getId().equals(teamId);
                                        int scoreFor = m.getHomeScore() != null && m.getAwayScore() != null
                                                        ? (isHome ? m.getHomeScore() : m.getAwayScore()) : 0;
                                        int scoreAgainst = m.getHomeScore() != null && m.getAwayScore() != null
                                                        ? (isHome ? m.getAwayScore() : m.getHomeScore()) : 0;

                                        pointsFor += scoreFor;
                                        pointsAgainst += scoreAgainst;

                                        if (scoreFor > scoreAgainst)
                                                wins++;
                                        else if (scoreFor == scoreAgainst && m.getHomeScore() != null)
                                                draws++;
                                        else
                                                losses++;

                                        UUID homeId = m.getHomeTeam() != null ? m.getHomeTeam().getId() : null;
                                        UUID awayId = m.getAwayTeam() != null ? m.getAwayTeam().getId() : null;

                                        UUID catId = m.getStage() != null && m.getStage().getCategory() != null
                                                        ? m.getStage().getCategory().getId()
                                                        : (m.getCategory() != null ? m.getCategory().getId() : categoryId);

                                        ScoringRules rules = rulesByCategory.computeIfAbsent(catId,
                                                        cId -> cId == null ? globalRules
                                                                        : formatConfigRepository.findByTournamentIdAndCategoryId(tournamentId, cId)
                                                                                        .map(ScoringRules::from)
                                                                                        .orElse(globalRules));

                                        long totalScoringEvents = matchScoringEventCounts.getOrDefault(m.getId(), 0L);
                                        boolean isZeroZero = m.getHomeScore() != null && m.getHomeScore() == 0
                                                        && m.getAwayScore() != null && m.getAwayScore() == 0;
                                        boolean triesKnown = (totalScoringEvents > 0) || isZeroZero;

                                        int homeTries = matchTeamTryCounts.getOrDefault(m.getId(), Collections.emptyMap()).getOrDefault(homeId, 0);
                                        int awayTries = matchTeamTryCounts.getOrDefault(m.getId(), Collections.emptyMap()).getOrDefault(awayId, 0);

                                        MatchPointsResult result = MatchPointsCalculator.calculate(
                                                        rules,
                                                        m.getHomeScore(),
                                                        m.getAwayScore(),
                                                        m.getResultType(),
                                                        m.getWinnerTeam() != null ? m.getWinnerTeam().getId() : null,
                                                        homeId,
                                                        awayId,
                                                        homeTries,
                                                        awayTries,
                                                        triesKnown
                                        );

                                        if (teamId.equals(homeId)) {
                                                tablePoints += result.home().tablePoints();
                                        } else if (teamId.equals(awayId)) {
                                                tablePoints += result.away().tablePoints();
                                        }
                                }
                        }

                        int pointsDifference = pointsFor - pointsAgainst;

                        // Events for this team
                        List<MatchEvent> teamEvents = events.stream()
                                        .filter(e -> e.getTeam().getId().equals(teamId))
                                        .toList();

                        int triesScored = countTries(teamEvents);
                        int conversions = countEvents(teamEvents, MatchEventType.CONVERSION);
                        int penalties = countEvents(teamEvents, MatchEventType.PENALTY);
                        int dropGoals = countEvents(teamEvents, MatchEventType.DROP_GOAL);
                        int yellowCards = countEvents(teamEvents, MatchEventType.YELLOW_CARD);
                        int redCards = countEvents(teamEvents, MatchEventType.RED_CARD);

                        stats.add(new TeamStatsResponse(
                                        teamId,
                                        team.getName(),
                                        team.getOrganisation() != null ? team.getOrganisation().getName() : null,
                                        matchesPlayed,
                                        wins,
                                        draws,
                                        losses,
                                        pointsFor,
                                        pointsAgainst,
                                        pointsDifference,
                                        triesScored,
                                        conversions,
                                        penalties,
                                        dropGoals,
                                        yellowCards,
                                        redCards,
                                        tablePoints));
                }

                return stats;
        }

        @Override
        public TournamentLeaderboardResponse getTournamentLeaderboard(UUID tournamentId, UUID categoryId) {
                java.util.Objects.requireNonNull(tournamentId, "Tournament ID must not be null");
                TournamentStatsSummaryResponse summary = getTournamentSummary(tournamentId, categoryId);
                List<PlayerStatsResponse> playerStats = getPlayerStatsForTournament(tournamentId, categoryId);
                List<TeamStatsResponse> teamStats = getTeamStatsForTournament(tournamentId, categoryId);

                // Top Players (Scorers): Total Points desc, then Tries desc
                List<PlayerLeaderboardEntry> topPlayers = playerStats.stream()
                                .sorted(Comparator.comparingInt((PlayerStatsResponse p) -> p.totalPoints()).reversed()
                                                .thenComparing(Comparator.comparingInt((PlayerStatsResponse p) -> p.tries())
                                                                .reversed()))
                                .map(p -> new PlayerLeaderboardEntry(
                                                p.playerId(),
                                                p.firstName(),
                                                p.lastName(),
                                                p.teamName(),
                                                p.tries(),
                                                p.conversions(),
                                                p.penalties(),
                                                p.dropGoals(),
                                                p.totalPoints(),
                                                p.yellowCards(),
                                                p.redCards()))
                                .toList();

                // Top Offenders (Discipline): Red Cards desc, then Yellow Cards desc
                List<PlayerLeaderboardEntry> topOffenders = playerStats.stream()
                                .filter(p -> p.redCards() > 0 || p.yellowCards() > 0)
                                .sorted(Comparator.comparingInt((PlayerStatsResponse p) -> p.redCards()).reversed()
                                                .thenComparing(Comparator.comparingInt((PlayerStatsResponse p) -> p.yellowCards())
                                                                .reversed()))
                                .map(p -> new PlayerLeaderboardEntry(
                                                p.playerId(),
                                                p.firstName(),
                                                p.lastName(),
                                                p.teamName(),
                                                p.tries(),
                                                p.conversions(),
                                                p.penalties(),
                                                p.dropGoals(),
                                                p.totalPoints(),
                                                p.yellowCards(),
                                                p.redCards()))
                                .toList();

                // Top Try Scorers: Tries desc, then Total Points desc
                List<PlayerLeaderboardEntry> topTryScorers = playerStats.stream()
                                .filter(p -> p.tries() > 0)
                                .sorted(Comparator.comparingInt((PlayerStatsResponse p) -> p.tries()).reversed()
                                                .thenComparing(Comparator.comparingInt((PlayerStatsResponse p) -> p.totalPoints())
                                                                .reversed()))
                                .map(p -> new PlayerLeaderboardEntry(
                                                p.playerId(),
                                                p.firstName(),
                                                p.lastName(),
                                                p.teamName(),
                                                p.tries(),
                                                p.conversions(),
                                                p.penalties(),
                                                p.dropGoals(),
                                                p.totalPoints(),
                                                p.yellowCards(),
                                                p.redCards()))
                                .toList();

                // Top Teams: TablePoints desc, Wins desc, PointsDiff desc
                List<TeamLeaderboardEntry> topTeams = teamStats.stream()
                                .sorted(Comparator.comparingInt((TeamStatsResponse t) -> t.tablePoints()).reversed()
                                                .thenComparing(Comparator.comparingInt((TeamStatsResponse t) -> t.wins())
                                                                .reversed())
                                                .thenComparing(Comparator
                                                                .comparingInt((TeamStatsResponse t) -> t.pointsDifference())
                                                                .reversed()))
                                .map(t -> new TeamLeaderboardEntry(
                                                t.teamId(),
                                                t.teamName(),
                                                t.organisationName(),
                                                t.wins(),
                                                t.triesScored(),
                                                t.pointsFor(),
                                                t.pointsDifference(),
                                                t.tablePoints()))
                                .toList();

                return new TournamentLeaderboardResponse(summary, topPlayers, topTeams, topOffenders, topTryScorers);
        }

        @Override
        public com.athleticaos.backend.dtos.public_api.PublicTournamentStatsResponse getPublicTournamentStats(
                        UUID tournamentId, UUID categoryId) {
                java.util.Objects.requireNonNull(tournamentId, "Tournament ID must not be null");
                TournamentStatsSummaryResponse summary = getTournamentSummary(tournamentId, categoryId);
                List<TournamentPlayerStatRow> playerRows = computeTournamentPlayerStatRows(tournamentId, categoryId);
                List<TeamStatsResponse> teamStats = getTeamStatsForTournament(tournamentId, categoryId);

                List<com.athleticaos.backend.dtos.public_api.PublicPlayerStatEntry> topScorers = playerRows.stream()
                                .sorted(Comparator.comparingInt(TournamentPlayerStatRow::totalPoints).reversed()
                                                .thenComparing(Comparator.comparingInt(TournamentPlayerStatRow::tries).reversed()))
                                .map(this::toPublicPlayerStatEntry)
                                .toList();

                List<com.athleticaos.backend.dtos.public_api.PublicPlayerStatEntry> topOffenders = playerRows.stream()
                                .filter(p -> p.redCards() > 0 || p.yellowCards() > 0)
                                .sorted(Comparator.comparingInt(TournamentPlayerStatRow::redCards).reversed()
                                                .thenComparing(Comparator.comparingInt(TournamentPlayerStatRow::yellowCards).reversed()))
                                .map(this::toPublicPlayerStatEntry)
                                .toList();

                List<com.athleticaos.backend.dtos.public_api.PublicPlayerStatEntry> topTryScorers = playerRows.stream()
                                .filter(p -> p.tries() > 0)
                                .sorted(Comparator.comparingInt(TournamentPlayerStatRow::tries).reversed()
                                                .thenComparing(Comparator.comparingInt(TournamentPlayerStatRow::totalPoints).reversed()))
                                .map(this::toPublicPlayerStatEntry)
                                .toList();

                List<com.athleticaos.backend.dtos.public_api.PublicTeamStatEntry> topTeams = teamStats.stream()
                                .sorted(Comparator.comparingInt(TeamStatsResponse::tablePoints).reversed()
                                                .thenComparing(Comparator.comparingInt(TeamStatsResponse::wins).reversed())
                                                .thenComparing(Comparator.comparingInt(TeamStatsResponse::pointsDifference).reversed()))
                                .map(t -> com.athleticaos.backend.dtos.public_api.PublicTeamStatEntry.builder()
                                                .teamId(t.teamId())
                                                .teamName(t.teamName())
                                                .organisationName(t.organisationName())
                                                .wins(t.wins())
                                                .triesScored(t.triesScored())
                                                .tablePoints(t.tablePoints())
                                                .build())
                                .toList();

                return com.athleticaos.backend.dtos.public_api.PublicTournamentStatsResponse.builder()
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

        private com.athleticaos.backend.dtos.public_api.PublicPlayerStatEntry toPublicPlayerStatEntry(
                        TournamentPlayerStatRow row) {
                var identity = com.athleticaos.backend.utils.PublicPlayerDisplay.from(row.player());
                return com.athleticaos.backend.dtos.public_api.PublicPlayerStatEntry.builder()
                                .playerId(identity.playerId())
                                .name(identity.fullName())
                                .playerRemoved(identity.removed())
                                .teamName(row.teamName())
                                .tries(row.tries())
                                .conversions(row.conversions())
                                .penalties(row.penalties())
                                .dropGoals(row.dropGoals())
                                .totalPoints(row.totalPoints())
                                .yellowCards(row.yellowCards())
                                .redCards(row.redCards())
                                .build();
        }

        @Override
        public PlayerStatsResponse getPlayerStatsAcrossTournaments(UUID playerId) {
                return computePlayerStats(playerId, null, false);
        }

        @Override
        public PlayerStatsResponse getPlayerStats(UUID playerId, UUID tournamentId) {
                return computePlayerStats(playerId, tournamentId, false);
        }

        @Override
        public PlayerStatsResponse getPublicPlayerStats(UUID playerId, UUID tournamentId) {
                return computePlayerStats(playerId, tournamentId, true);
        }

        private PlayerStatsResponse computePlayerStats(UUID playerId, UUID tournamentId, boolean publishedOnly) {
                java.util.Objects.requireNonNull(playerId, "Player ID must not be null");

                // 1. Fetch Lineups (Matches Played)
                List<com.athleticaos.backend.entities.MatchLineup> lineups = publishedOnly
                                ? matchLineupRepository.findPublicByPlayerId(playerId)
                                : matchLineupRepository.findByPlayerId(playerId);

                if (tournamentId != null) {
                        lineups = lineups.stream()
                                        .filter(l -> l.getMatch() != null && l.getMatch().getTournament() != null
                                                        && l.getMatch().getTournament().getId().equals(tournamentId))
                                        .collect(Collectors.toList());
                }

                // 2. Fetch Events where this player is the primary player (for scoring stats)
                List<MatchEvent> playerEvents = publishedOnly
                                ? matchEventRepository.findPublicByPlayerId(playerId)
                                : matchEventRepository.findByPlayer_Id(playerId);

                if (tournamentId != null) {
                        playerEvents = playerEvents.stream()
                                        .filter(e -> e.getMatch() != null && e.getMatch().getTournament() != null
                                                        && e.getMatch().getTournament().getId().equals(tournamentId))
                                        .collect(Collectors.toList());
                }

                // 3. Aggregate Stats (only count events where player is the primary actor)
                int tries = countTries(playerEvents);
                int conversions = countEvents(playerEvents, MatchEventType.CONVERSION);
                int penalties = countEvents(playerEvents, MatchEventType.PENALTY);
                int dropGoals = countEvents(playerEvents, MatchEventType.DROP_GOAL);
                int yellowCards = countEvents(playerEvents, MatchEventType.YELLOW_CARD);
                int redCards = countEvents(playerEvents, MatchEventType.RED_CARD);
                int totalPoints = playerEvents.stream().mapToInt(this::getPointsForEvent).sum();

                // 4. Get Player Details
                String firstName = "";
                String lastName = "";
                String currentTeamName = null;

                if (!lineups.isEmpty()) {
                        final List<com.athleticaos.backend.entities.MatchLineup> effectiveLineups = lineups;
                        Player p = effectiveLineups.get(0).getPlayer();
                        firstName = p.getPerson().getFirstName();
                        lastName = p.getPerson().getLastName();
                        if (tournamentId != null) {
                                currentTeamName = effectiveLineups.stream()
                                                .filter(l -> l.getTeam() != null)
                                                .findFirst()
                                                .map(l -> l.getTeam().getName())
                                                .orElse(null);
                        } else {
                                // Get the team from the most relevant tournament:
                                // 1. Prefer teams from active (LIVE/PUBLISHED) tournaments
                                // 2. Fall back to the most recent match date
                                currentTeamName = effectiveLineups.stream()
                                                .filter(l -> l.getMatch() != null && l.getMatch().getTournament() != null)
                                                .filter(l -> {
                                                        var status = l.getMatch().getTournament().getStatus();
                                                        return status == com.athleticaos.backend.enums.TournamentStatus.LIVE
                                                                        || status == com.athleticaos.backend.enums.TournamentStatus.PUBLISHED;
                                                })
                                                .sorted((l1, l2) -> {
                                                        var s1 = l1.getMatch().getTournament().getStatus();
                                                        var s2 = l2.getMatch().getTournament().getStatus();
                                                        if (s1 == com.athleticaos.backend.enums.TournamentStatus.LIVE
                                                                        && s2 != com.athleticaos.backend.enums.TournamentStatus.LIVE)
                                                                return -1;
                                                        if (s2 == com.athleticaos.backend.enums.TournamentStatus.LIVE
                                                                        && s1 != com.athleticaos.backend.enums.TournamentStatus.LIVE)
                                                                return 1;
                                                        var d1 = l1.getMatch().getMatchDate();
                                                        var d2 = l2.getMatch().getMatchDate();
                                                        if (d1 == null || d2 == null)
                                                                return 0;
                                                        return d2.compareTo(d1);
                                                })
                                                .findFirst()
                                                .map(l -> l.getTeam().getName())
                                                .orElseGet(() -> effectiveLineups.stream()
                                                                .filter(l -> l.getMatch() != null && l.getMatch().getMatchDate() != null)
                                                                .sorted((l1, l2) -> l2.getMatch().getMatchDate()
                                                                                .compareTo(l1.getMatch().getMatchDate()))
                                                                .findFirst()
                                                                .map(l -> l.getTeam().getName())
                                                                .orElse(null));
                        }
                } else if (!playerEvents.isEmpty()) {
                        Player p = playerEvents.get(0).getPlayer();
                        firstName = p.getPerson().getFirstName();
                        lastName = p.getPerson().getLastName();
                }

                // 5. Generate Match History
                List<com.athleticaos.backend.entities.MatchLineup> statsLineups = publishedOnly
                                ? lineups.stream()
                                                .filter(l -> l.getMatch() != null
                                                                && PlayerStatsCalculator.hasMatchStarted(l.getMatch().getStatus()))
                                                .collect(Collectors.toList())
                                : lineups;

                Map<UUID, List<MatchEvent>> playerEventsByMatch = playerEvents.stream()
                                .collect(Collectors.groupingBy(e -> e.getMatch().getId()));

                Map<UUID, List<MatchEvent>> allMatchEventsCache = new HashMap<>();

                int[] matchesPlayedAcc = { 0 };
                int[] totalMinutesAcc = { 0 };

                List<PlayerMatchStatsDTO> recentMatches = statsLineups.stream()
                                .map(lineup -> {
                                        Match match = lineup.getMatch();
                                        List<MatchEvent> matchPlayerEvents = playerEventsByMatch
                                                        .getOrDefault(match.getId(), new ArrayList<>());

                                        List<MatchEvent> allMatchEvents = allMatchEventsCache.computeIfAbsent(
                                                        match.getId(),
                                                        id -> matchEventRepository.findAllByMatchIdIncludingDeleted(id));

                                        int mPoints = matchPlayerEvents.stream()
                                                        .mapToInt(this::getPointsForEvent).sum();
                                        int mTries = (int) matchPlayerEvents.stream()
                                                        .filter(e -> e.getEventType() == MatchEventType.TRY).count();
                                        int mYellow = (int) matchPlayerEvents.stream()
                                                        .filter(e -> e.getEventType() == MatchEventType.YELLOW_CARD)
                                                        .count();
                                        int mRed = (int) matchPlayerEvents.stream()
                                                        .filter(e -> e.getEventType() == MatchEventType.RED_CARD)
                                                        .count();

                                        String opponentName = "Unknown";
                                        String result = "N/A";

                                        if (match.getHomeTeam() != null && match.getAwayTeam() != null) {
                                                boolean isHome = match.getHomeTeam().getId()
                                                                .equals(lineup.getTeam().getId());
                                                opponentName = isHome ? match.getAwayTeam().getName()
                                                                : match.getHomeTeam().getName();

                                                if (match.getStatus() == MatchStatus.COMPLETED
                                                                && match.getHomeScore() != null
                                                                && match.getAwayScore() != null) {
                                                        int myScore = isHome ? match.getHomeScore()
                                                                        : match.getAwayScore();
                                                        int opScore = isHome ? match.getAwayScore()
                                                                        : match.getHomeScore();
                                                        String winLoss = myScore > opScore ? "W"
                                                                        : (myScore == opScore ? "D" : "L");
                                                        result = winLoss + " " + myScore + "-" + opScore;
                                                }
                                        }

                                        int duration = PlayerStatsCalculator.DEFAULT_MATCH_DURATION_MINUTES;
                                        if (match.getTournament() != null) {
                                                UUID catId = (match.getStage() != null
                                                                && match.getStage().getCategory() != null)
                                                                                ? match.getStage().getCategory().getId()
                                                                                : (match.getCategory() != null
                                                                                                ? match.getCategory()
                                                                                                                .getId()
                                                                                                : null);
                                                com.athleticaos.backend.entities.TournamentFormatConfig config = match
                                                                .getTournament().getFormatConfig(catId);
                                                if (config != null) {
                                                        duration = config.getMatchDurationMinutes();
                                                }
                                        }

                                        com.athleticaos.backend.enums.LineupRole effectiveRole = PlayerStatsCalculator
                                                        .effectiveRole(lineup.getRole(), lineup.isStarter());
                                        boolean wasOriginallyStarter = effectiveRole == com.athleticaos.backend.enums.LineupRole.STARTER;

                                        boolean tookPart = PlayerStatsCalculator.tookPartFromEntities(
                                                        match.getStatus(), match.getResultType(), playerId, effectiveRole, allMatchEvents);
                                        int minutesPlayedVal = PlayerStatsCalculator.calculateMinutesPlayedFromEntities(
                                                        match.getStatus(), match.getResultType(), playerId, effectiveRole, allMatchEvents, duration);
                                        boolean didNotPlay = PlayerStatsCalculator.isDidNotPlayFromEntities(
                                                        match.getStatus(), match.getResultType(), playerId, effectiveRole, allMatchEvents);

                                        if (tookPart) {
                                                matchesPlayedAcc[0]++;
                                        }
                                        totalMinutesAcc[0] += minutesPlayedVal;

                                        String minutesStr;
                                        if (match.getStatus() != MatchStatus.COMPLETED
                                                        || PlayerStatsCalculator.isUnplayedResult(match.getResultType())) {
                                                minutesStr = "-";
                                        } else if (didNotPlay) {
                                                minutesStr = "DNP";
                                        } else if (!wasOriginallyStarter && minutesPlayedVal > 0) {
                                                minutesStr = minutesPlayedVal + " (Sub)";
                                        } else {
                                                minutesStr = String.valueOf(minutesPlayedVal);
                                        }

                                        String teamName = lineup.getTeam() != null
                                                        ? lineup.getTeam().getName()
                                                        : null;
                                        String tournamentName = match.getTournament() != null
                                                        ? match.getTournament().getName()
                                                        : null;
                                        UUID tId = match.getTournament() != null
                                                        ? match.getTournament().getId()
                                                        : null;
                                        String tStatus = match.getTournament() != null && match.getTournament().getStatus() != null
                                                        ? match.getTournament().getStatus().name()
                                                        : null;

                                        return new PlayerMatchStatsDTO(
                                                        match.getId(),
                                                        match.getMatchDate(),
                                                        opponentName,
                                                        result,
                                                        mTries,
                                                        mPoints,
                                                        mYellow,
                                                        mRed,
                                                        minutesStr,
                                                        teamName,
                                                        tournamentName,
                                                        tId,
                                                        tStatus);
                                })
                                .sorted((m1, m2) -> {
                                        if (m1.matchDate() == null || m2.matchDate() == null)
                                                return 0;
                                        return m2.matchDate().compareTo(m1.matchDate());
                                })
                                .collect(Collectors.toList());

                int matchesPlayed = matchesPlayedAcc[0];
                int totalMinutesPlayed = totalMinutesAcc[0];

                return new PlayerStatsResponse(
                                playerId,
                                firstName,
                                lastName,
                                currentTeamName,
                                matchesPlayed,
                                tries,
                                conversions,
                                penalties,
                                dropGoals,
                                yellowCards,
                                redCards,
                                totalPoints,
                                totalMinutesPlayed,
                                recentMatches);
        }

        @Override
        public TeamStatsResponse getTeamStats(UUID teamId, UUID tournamentId) {
                return computeTeamStats(teamId, tournamentId, false);
        }

        @Override
        public TeamStatsResponse getPublicTeamStats(UUID teamId, UUID tournamentId) {
                return computeTeamStats(teamId, tournamentId, true);
        }

        private TeamStatsResponse computeTeamStats(UUID teamId, UUID tournamentId, boolean publicOnly) {
                java.util.Objects.requireNonNull(teamId, "Team ID must not be null");
                Team team = teamRepository.findById(teamId)
                                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("Team not found"));

                List<Match> matches = publicOnly
                                ? (tournamentId == null
                                                ? matchRepository.findPublicByTeamId(teamId)
                                                : matchRepository.findPublicByTeamIdAndTournamentId(teamId, tournamentId))
                                : (tournamentId == null
                                                ? matchRepository.findByHomeTeamIdOrAwayTeamId(teamId, teamId)
                                                : matchRepository.findByTeamIdAndTournamentId(teamId, tournamentId));

                int matchesPlayed = 0;
                int wins = 0;
                int draws = 0;
                int losses = 0;
                int pointsFor = 0;
                int pointsAgainst = 0;

                for (Match m : matches) {
                        if (m.getStatus() == MatchStatus.COMPLETED && m.getHomeScore() != null
                                        && m.getAwayScore() != null) {
                                matchesPlayed++;
                                boolean isHome = m.getHomeTeam() != null && m.getHomeTeam().getId().equals(teamId);
                                int scoreFor = isHome ? m.getHomeScore() : m.getAwayScore();
                                int scoreAgainst = isHome ? m.getAwayScore() : m.getHomeScore();

                                pointsFor += scoreFor;
                                pointsAgainst += scoreAgainst;

                                if (scoreFor > scoreAgainst) {
                                        wins++;
                                } else if (scoreFor == scoreAgainst) {
                                        draws++;
                                } else {
                                        losses++;
                                }
                        }
                }

                int pointsDifference = pointsFor - pointsAgainst;

                // Fetch event counts for this team
                List<Object[]> eventCounts = publicOnly
                                ? (tournamentId == null
                                                ? matchEventRepository.countPublicEventsByTeamIdGroupByEventType(teamId)
                                                : matchEventRepository.countPublicEventsByTeamIdAndTournamentIdGroupByEventType(teamId, tournamentId))
                                : (tournamentId == null
                                                ? matchEventRepository.countEventsByTeamIdGroupByEventType(teamId)
                                                : matchEventRepository.countEventsByTeamIdAndTournamentIdGroupByEventType(teamId, tournamentId));

                int tries = 0;
                int conversions = 0;
                int penalties = 0;
                int dropGoals = 0;
                int yellowCards = 0;
                int redCards = 0;

                for (Object[] row : eventCounts) {
                        if (row[0] != null && row[1] != null) {
                                MatchEventType type = (MatchEventType) row[0];
                                int count = ((Long) row[1]).intValue();
                                switch (type) {
                                        case TRY, SUPER_TRY -> tries += count;
                                        case CONVERSION -> conversions = count;
                                        case PENALTY -> penalties = count;
                                        case DROP_GOAL -> dropGoals = count;
                                        case YELLOW_CARD -> yellowCards = count;
                                        case RED_CARD -> redCards = count;
                                        case SUBSTITUTION, PENALTY_TRY, INJURY, SCRUM, LINEOUT, OTHER -> {}
                                }
                        }
                }

                int tablePoints = wins * 4 + draws * 2;

                return new TeamStatsResponse(
                                teamId,
                                team.getName(),
                                team.getOrganisation() != null ? team.getOrganisation().getName() : null,
                                matchesPlayed,
                                wins,
                                draws,
                                losses,
                                pointsFor,
                                pointsAgainst,
                                pointsDifference,
                                tries,
                                conversions,
                                penalties,
                                dropGoals,
                                yellowCards,
                                redCards,
                                tablePoints
                );
        }

        @Override
        public com.athleticaos.backend.dtos.public_api.PublicTeamStatsResponse calculateTeamMatchStats(
                        List<MatchEvent> events, String teamName) {
                int tries = 0;
                int conversions = 0;
                int penalties = 0;
                int yellowCards = 0;
                int redCards = 0;

                for (MatchEvent event : events) {
                        // Null safety for team
                        if (teamName != null && event.getTeam() != null && teamName.equals(event.getTeam().getName())) {
                                switch (event.getEventType()) {
                                        case TRY:
                                        case SUPER_TRY:
                                                tries++;
                                                break;
                                        case CONVERSION:
                                                conversions++;
                                                break;
                                        case PENALTY:
                                                penalties++;
                                                break;
                                        case YELLOW_CARD:
                                                yellowCards++;
                                                break;
                                        case RED_CARD:
                                                redCards++;
                                                break;
                                        default:
                                                break;
                                }
                        }
                }

                return com.athleticaos.backend.dtos.public_api.PublicTeamStatsResponse.builder()
                                .tries(tries)
                                .conversions(conversions)
                                .penalties(penalties)
                                .yellowCards(yellowCards)
                                .redCards(redCards)
                                .build();
        }

        private int countEvents(List<MatchEvent> events, MatchEventType type) {
                return (int) events.stream().filter(e -> e.getEventType() == type).count();
        }

        /**
         * A super try is a try worth 7 points rather than 5, so it belongs in the same
         * tally as a normal try — otherwise it disappears from try counts and
         * top-scorer tables.
         */
        private int countTries(List<MatchEvent> events) {
                return countEvents(events, MatchEventType.TRY) + countEvents(events, MatchEventType.SUPER_TRY);
        }

        @Override
        public int getPointsForEventType(MatchEventType eventType) {
                return PlayerStatsCalculator.pointsForEventType(eventType);
        }

        private int getPointsForEvent(MatchEvent event) {
                return getPointsForEventType(event.getEventType());
        }
}
