package com.athleticaos.backend.services.stats;

import com.athleticaos.backend.dtos.stats.PlayerMatchEventRow;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlayerStatsCalculatorTest {

    private static final UUID MATCH_ID = UUID.randomUUID();
    private static final UUID PLAYER_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();

    @Test
    void hasMatchStarted_matchesOnlyOngoingLiveAndCompleted() {
        assertThat(PlayerStatsCalculator.hasMatchStarted(MatchStatus.ONGOING)).isTrue();
        assertThat(PlayerStatsCalculator.hasMatchStarted(MatchStatus.LIVE)).isTrue();
        assertThat(PlayerStatsCalculator.hasMatchStarted(MatchStatus.COMPLETED)).isTrue();

        assertThat(PlayerStatsCalculator.hasMatchStarted(MatchStatus.SCHEDULED)).isFalse();
        assertThat(PlayerStatsCalculator.hasMatchStarted(MatchStatus.CANCELLED)).isFalse();
        assertThat(PlayerStatsCalculator.hasMatchStarted(null)).isFalse();
    }

    @Test
    void isUnplayedResult_matchesOnlyWalkoverAndBye() {
        assertThat(PlayerStatsCalculator.isUnplayedResult(MatchResultType.WALKOVER)).isTrue();
        assertThat(PlayerStatsCalculator.isUnplayedResult(MatchResultType.BYE)).isTrue();

        assertThat(PlayerStatsCalculator.isUnplayedResult(MatchResultType.NORMAL)).isFalse();
        assertThat(PlayerStatsCalculator.isUnplayedResult(null)).isFalse();
    }

    @Test
    void scheduledCancelledAndNullStatus_yieldNoAppearanceZeroMinutesAndNotDnp() {
        List<PlayerMatchEventRow> subOn = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, 20));

        for (MatchStatus status : new MatchStatus[]{MatchStatus.SCHEDULED, MatchStatus.CANCELLED, null}) {
            assertThat(PlayerStatsCalculator.tookPart(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.STARTER, List.of())).isFalse();
            assertThat(PlayerStatsCalculator.tookPart(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn)).isFalse();
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.STARTER, List.of(), 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn, 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.isDidNotPlay(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of())).isFalse();
        }
    }

    @Test
    void liveAndOngoing_countAppearanceForStarterAndSubOn_zeroForUnusedBench_andAlwaysZeroMinutes() {
        List<PlayerMatchEventRow> subOnTimed = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, 35));
        List<PlayerMatchEventRow> subOnNullMinute = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, null));

        for (MatchStatus status : new MatchStatus[]{MatchStatus.LIVE, MatchStatus.ONGOING}) {
            assertThat(PlayerStatsCalculator.tookPart(status, null, PLAYER_ID, LineupRole.STARTER, List.of())).isTrue();
            assertThat(PlayerStatsCalculator.tookPart(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOnTimed)).isTrue();
            assertThat(PlayerStatsCalculator.tookPart(status, null, PLAYER_ID, LineupRole.BENCH, subOnNullMinute)).isTrue();
            assertThat(PlayerStatsCalculator.tookPart(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of())).isFalse();

            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.STARTER, List.of(), 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOnTimed, 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.isDidNotPlay(status, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of())).isFalse();
        }
    }

    @Test
    void walkoverAndBye_yieldNoAppearanceZeroMinutesAndNotDnp_evenWhenCompleted() {
        List<PlayerMatchEventRow> subOn = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, 20));

        for (MatchResultType resultType : new MatchResultType[]{MatchResultType.WALKOVER, MatchResultType.BYE}) {
            assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.STARTER, List.of())).isFalse();
            assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.BENCH, subOn)).isFalse();
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.STARTER, List.of(), 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.BENCH, subOn, 80))
                    .isEqualTo(0);
            assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.BENCH, List.of())).isFalse();
            assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, resultType, PLAYER_ID, LineupRole.STARTER, List.of())).isFalse();
        }
    }

    @Test
    void completedMatch_handlesStarterSubOnLastMinuteSubNullMinuteSubAndUnusedBench() {
        List<PlayerMatchEventRow> subOn50 = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, 50));
        List<PlayerMatchEventRow> subOn80 = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, 80));
        List<PlayerMatchEventRow> subOnNullMinute = List.of(
                new PlayerMatchEventRow(MATCH_ID, MatchEventType.SUBSTITUTION, OTHER_ID, PLAYER_ID, null));

        // Starter (NORMAL and null result types)
        for (MatchResultType rt : new MatchResultType[]{MatchResultType.NORMAL, null}) {
            assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, rt, PLAYER_ID, LineupRole.STARTER, List.of())).isTrue();
            assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, rt, PLAYER_ID, LineupRole.STARTER, List.of(), 80))
                    .isEqualTo(80);
            assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, rt, PLAYER_ID, LineupRole.STARTER, List.of())).isFalse();
        }

        // Bench subbed on at 50'
        assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn50)).isTrue();
        assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn50, 80))
                .isEqualTo(30);
        assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn50)).isFalse();

        // Bench subbed on in last minute (80' of 80') -> 1 appearance, 0 mins, not DNP
        assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn80)).isTrue();
        assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn80, 80))
                .isEqualTo(0);
        assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOn80)).isFalse();

        // Bench subbed on with null minute -> 1 appearance, 0 mins, not DNP
        assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOnNullMinute)).isTrue();
        assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOnNullMinute, 80))
                .isEqualTo(0);
        assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, subOnNullMinute)).isFalse();

        // Unused bench -> 0 appearance, 0 mins, DNP
        assertThat(PlayerStatsCalculator.tookPart(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of())).isFalse();
        assertThat(PlayerStatsCalculator.calculateMinutesPlayed(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of(), 80))
                .isEqualTo(0);
        assertThat(PlayerStatsCalculator.isDidNotPlay(MatchStatus.COMPLETED, MatchResultType.NORMAL, PLAYER_ID, LineupRole.BENCH, List.of())).isTrue();
    }
}
