package com.athleticaos.backend.services.stats;

import com.athleticaos.backend.dtos.stats.PlayerMatchEventRow;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.TournamentFormatConfig;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared pure calculations for player match stats (points, tries, minutes, DNP, outcome)
 * reused by both {@code StatisticsServiceImpl} and {@code PlayerMatchesServiceImpl}.
 */
public final class PlayerStatsCalculator {

    public static final int DEFAULT_MATCH_DURATION_MINUTES = 80;
    public static final String STARTED_STATUSES_JPQL =
            "(com.athleticaos.backend.enums.MatchStatus.ONGOING, " +
            "com.athleticaos.backend.enums.MatchStatus.LIVE, " +
            "com.athleticaos.backend.enums.MatchStatus.COMPLETED)";
    public static final String UNPLAYED_RESULT_TYPES_JPQL =
            "(com.athleticaos.backend.enums.MatchResultType.WALKOVER, " +
            "com.athleticaos.backend.enums.MatchResultType.BYE)";
    private static final String DECIDED_BY_JOINT_WINNERS = "JOINT_WINNERS";

    private PlayerStatsCalculator() {
    }

    public static boolean hasMatchStarted(MatchStatus status) {
        return status == MatchStatus.ONGOING
                || status == MatchStatus.LIVE
                || status == MatchStatus.COMPLETED;
    }

    public static boolean isUnplayedResult(MatchResultType resultType) {
        return resultType == MatchResultType.WALKOVER
                || resultType == MatchResultType.BYE;
    }

    public static int pointsForEventType(MatchEventType eventType) {
        if (eventType == null) {
            return 0;
        }
        return switch (eventType) {
            case TRY -> 5;
            case SUPER_TRY, PENALTY_TRY -> 7;
            case CONVERSION -> 2;
            case PENALTY, DROP_GOAL -> 3;
            default -> 0;
        };
    }

    public static boolean isTryEvent(MatchEventType eventType) {
        return eventType == MatchEventType.TRY || eventType == MatchEventType.SUPER_TRY;
    }

    public static LineupRole effectiveRole(LineupRole role, boolean isStarter) {
        if (role != null) {
            return role;
        }
        return isStarter ? LineupRole.STARTER : LineupRole.BENCH;
    }

    /**
     * A player took part in a match iff the match has started (ONGOING, LIVE, or COMPLETED),
     * is not an unplayed result (WALKOVER or BYE), and the player was a starter or came on
     * as a substitute (decided from role and substitution events, never from minutes).
     */
    public static boolean tookPart(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole effectiveRole,
            List<PlayerMatchEventRow> matchEvents) {
        if (!hasMatchStarted(status) || isUnplayedResult(resultType)) {
            return false;
        }
        if (effectiveRole == LineupRole.STARTER) {
            return true;
        }
        if (playerId == null || matchEvents == null || matchEvents.isEmpty()) {
            return false;
        }
        for (PlayerMatchEventRow event : matchEvents) {
            if (event.eventType() == MatchEventType.SUBSTITUTION
                    && playerId.equals(event.relatedPlayerId())) {
                return true;
            }
        }
        return false;
    }

    public static boolean tookPartFromEntities(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole effectiveRole,
            List<MatchEvent> allMatchEvents) {
        return tookPart(status, resultType, playerId, effectiveRole, toEventRows(allMatchEvents));
    }

    /**
     * True only for a played COMPLETED match (not WALKOVER or BYE) where a bench player did not come on.
     */
    public static boolean isDidNotPlay(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole effectiveRole,
            List<PlayerMatchEventRow> matchEvents) {
        return status == MatchStatus.COMPLETED
                && !isUnplayedResult(resultType)
                && effectiveRole == LineupRole.BENCH
                && !tookPart(status, resultType, playerId, effectiveRole, matchEvents);
    }

    public static boolean isDidNotPlayFromEntities(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole effectiveRole,
            List<MatchEvent> allMatchEvents) {
        return isDidNotPlay(status, resultType, playerId, effectiveRole, toEventRows(allMatchEvents));
    }

    public static int resolveMatchDurationMinutes(
            UUID tournamentId,
            UUID categoryId,
            Map<UUID, List<TournamentFormatConfig>> configsByTournament) {
        if (tournamentId == null || configsByTournament == null) {
            return DEFAULT_MATCH_DURATION_MINUTES;
        }
        List<TournamentFormatConfig> configs = configsByTournament.get(tournamentId);
        if (configs == null || configs.isEmpty()) {
            return DEFAULT_MATCH_DURATION_MINUTES;
        }
        if (categoryId != null) {
            for (TournamentFormatConfig cfg : configs) {
                if (cfg.getCategory() != null && categoryId.equals(cfg.getCategory().getId())
                        && cfg.getMatchDurationMinutes() != null) {
                    return cfg.getMatchDurationMinutes();
                }
            }
        }
        for (TournamentFormatConfig cfg : configs) {
            if (cfg.getCategory() == null && cfg.getMatchDurationMinutes() != null) {
                return cfg.getMatchDurationMinutes();
            }
        }
        return DEFAULT_MATCH_DURATION_MINUTES;
    }

    /**
     * Calculates minutes a player spent on the field using thin event projections.
     * Minutes are counted only for played COMPLETED matches (not WALKOVER or BYE);
     * all other statuses or unplayed result types return 0.
     * For substitution events: {@code playerId} goes OFF, {@code relatedPlayerId} comes ON.
     * Red cards for {@code playerId} also end their time on the field.
     */
    public static int calculateMinutesPlayed(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole originalRole,
            List<PlayerMatchEventRow> matchEvents,
            int matchDuration) {
        if (status != MatchStatus.COMPLETED || isUnplayedResult(resultType)) {
            return 0;
        }
        boolean isOn = originalRole == LineupRole.STARTER;
        int lastTime = 0;
        int totalMinutes = 0;

        if (matchEvents != null && !matchEvents.isEmpty()) {
            List<PlayerMatchEventRow> sortedEvents = new ArrayList<>(matchEvents);
            sortedEvents.sort(Comparator.comparingInt(e -> e.minute() != null ? e.minute() : 0));

            for (PlayerMatchEventRow event : sortedEvents) {
                if (event.minute() == null) {
                    continue;
                }
                int eventTime = event.minute();

                if (isOn) {
                    if (event.eventType() == MatchEventType.SUBSTITUTION
                            && playerId.equals(event.playerId())) {
                        totalMinutes += (eventTime - lastTime);
                        isOn = false;
                        lastTime = eventTime;
                    } else if (event.eventType() == MatchEventType.RED_CARD
                            && playerId.equals(event.playerId())) {
                        totalMinutes += (eventTime - lastTime);
                        isOn = false;
                        lastTime = eventTime;
                    }
                } else {
                    if (event.eventType() == MatchEventType.SUBSTITUTION
                            && playerId.equals(event.relatedPlayerId())) {
                        isOn = true;
                        lastTime = eventTime;
                    }
                }
            }
        }

        if (isOn) {
            totalMinutes += (matchDuration - lastTime);
            if (totalMinutes > matchDuration) {
                totalMinutes = matchDuration;
            }
        }

        return totalMinutes;
    }

    public static int calculateMinutesPlayedFromEntities(
            MatchStatus status,
            MatchResultType resultType,
            UUID playerId,
            LineupRole originalRole,
            List<MatchEvent> allMatchEvents,
            int matchDuration) {
        if (status != MatchStatus.COMPLETED || isUnplayedResult(resultType)) {
            return 0;
        }
        return calculateMinutesPlayed(status, resultType, playerId, originalRole, toEventRows(allMatchEvents), matchDuration);
    }

    private static List<PlayerMatchEventRow> toEventRows(List<MatchEvent> allMatchEvents) {
        if (allMatchEvents == null || allMatchEvents.isEmpty()) {
            return List.of();
        }
        List<PlayerMatchEventRow> rows = new ArrayList<>(allMatchEvents.size());
        for (MatchEvent e : allMatchEvents) {
            rows.add(new PlayerMatchEventRow(
                    e.getMatch() != null ? e.getMatch().getId() : null,
                    e.getEventType(),
                    e.getPlayer() != null ? e.getPlayer().getId() : null,
                    e.getRelatedPlayer() != null ? e.getRelatedPlayer().getId() : null,
                    e.getMinute()
            ));
        }
        return rows;
    }

    /**
     * Resolves W/L/D from the given team's perspective using the same rules as #253:
     * COMPLETED matches only; JOINT_WINNERS is W; explicit winnerTeam (walkovers / tie-breaks)
     * decides W/L; otherwise score comparison decides W/D/L.
     */
    public static String resolveOutcome(Match match, UUID playerTeamId) {
        if (match == null || playerTeamId == null || match.getStatus() != MatchStatus.COMPLETED) {
            return null;
        }
        UUID homeTeamId = match.getHomeTeam() != null ? match.getHomeTeam().getId() : null;
        UUID awayTeamId = match.getAwayTeam() != null ? match.getAwayTeam().getId() : null;
        boolean isHome = playerTeamId.equals(homeTeamId);
        boolean isAway = playerTeamId.equals(awayTeamId);
        if (!isHome && !isAway) {
            return null;
        }
        if (DECIDED_BY_JOINT_WINNERS.equals(match.getDecidedBy())) {
            return "W";
        }
        UUID winnerTeamId = match.getWinnerTeam() != null ? match.getWinnerTeam().getId() : null;
        if (winnerTeamId != null) {
            return playerTeamId.equals(winnerTeamId) ? "W" : "L";
        }
        Integer homeScore = match.getHomeScore();
        Integer awayScore = match.getAwayScore();
        if (homeScore != null && awayScore != null) {
            if (homeScore.equals(awayScore)) {
                return "D";
            }
            int scoreFor = isHome ? homeScore : awayScore;
            int scoreAgainst = isHome ? awayScore : homeScore;
            return scoreFor > scoreAgainst ? "W" : "L";
        }
        return null;
    }
}
