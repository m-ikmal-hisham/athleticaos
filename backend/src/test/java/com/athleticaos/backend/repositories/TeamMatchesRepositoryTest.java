package com.athleticaos.backend.repositories;

import com.athleticaos.backend.dtos.public_api.TeamMatchCounts;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@ActiveProfiles("test")
class TeamMatchesRepositoryTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private MatchRepository matchRepository;

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 24);
    private static final LocalDate LIVE_FROM = TODAY.minusDays(1);
    private static final LocalTime NOW_TIME = LocalTime.of(12, 0);
    private static final Set<UUID> SENTINEL = Set.of(new UUID(0L, 0L));

    private Team targetTeam;
    private Team opponentA;
    private Team opponentB;
    private Tournament publishedTournament;
    private Tournament publishedTournament2;
    private Tournament ownDraftTournament;
    private Tournament otherDraftTournament;
    private Tournament deletedPublishedTournament;

    @BeforeEach
    void setUp() {
        Organisation orgA = em.persist(Organisation.builder()
                .name("Org A").slug("org-a").orgType("CLUB").build());
        Organisation orgB = em.persist(Organisation.builder()
                .name("Org B").slug("org-b").orgType("CLUB").build());

        targetTeam = em.persist(Team.builder()
                .name("Harimau").slug("harimau").organisation(orgA).category("MENS").ageGroup("SENIOR").build());
        opponentA = em.persist(Team.builder()
                .name("Lions").slug("lions").organisation(orgA).category("MENS").ageGroup("SENIOR").build());
        opponentB = em.persist(Team.builder()
                .name("Eagles").slug("eagles").organisation(orgB).category("MENS").ageGroup("SENIOR").build());

        publishedTournament = em.persist(Tournament.builder()
                .name("KL 7s").slug("kl-7s").organiserOrg(orgA)
                .startDate(TODAY.minusDays(10)).endDate(TODAY.plusDays(10))
                .venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());

        publishedTournament2 = em.persist(Tournament.builder()
                .name("Penang 10s").slug("penang-10s").organiserOrg(orgB)
                .startDate(TODAY.minusYears(2)).endDate(TODAY.plusMonths(6))
                .venue("Padang").level("STATE")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());

        ownDraftTournament = em.persist(Tournament.builder()
                .name("Own Draft").slug("own-draft").organiserOrg(orgA)
                .startDate(TODAY).endDate(TODAY.plusDays(5))
                .venue("Draft Field").level("CLUB")
                .isPublished(false).status(TournamentStatus.DRAFT).deleted(false).build());

        otherDraftTournament = em.persist(Tournament.builder()
                .name("Other Draft").slug("other-draft").organiserOrg(orgB)
                .startDate(TODAY).endDate(TODAY.plusDays(5))
                .venue("Secret Field").level("CLUB")
                .isPublished(false).status(TournamentStatus.DRAFT).deleted(false).build());

        deletedPublishedTournament = em.persist(Tournament.builder()
                .name("Deleted Tour").slug("deleted-tour").organiserOrg(orgA)
                .startDate(TODAY).endDate(TODAY.plusDays(5))
                .venue("Gone Field").level("CLUB")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(true).build());
    }

    private Match persistMatch(
            Tournament t, Team home, Team away,
            MatchStatus status, LocalDate date, LocalTime time,
            MatchResultType resultType, boolean deleted) {
        return em.persist(Match.builder()
                .tournament(t)
                .homeTeam(home)
                .awayTeam(away)
                .status(status)
                .matchDate(date)
                .kickOffTime(time)
                .resultType(resultType)
                .deleted(deleted)
                .build());
    }

    @Test
    void publicQueries_enforcePublishedHomeOrAwayOrderingByeCancelledAndPaging() {
        // Upcoming matches (should appear in this exact order):
        // 1. LIVE today (home)
        Match liveMatch = persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.LIVE, TODAY, LocalTime.of(11, 30), MatchResultType.NORMAL, false);
        // 2. ONGOING yesterday evening (away, >= liveFrom)
        Match ongoingMatch = persistMatch(publishedTournament, opponentA, targetTeam,
                MatchStatus.ONGOING, LIVE_FROM, LocalTime.of(23, 0), null, false);
        // 3. SCHEDULED today at 13:00 (away, >= nowTime)
        Match schedTodayLater = persistMatch(publishedTournament, opponentB, targetTeam,
                MatchStatus.SCHEDULED, TODAY, LocalTime.of(13, 0), null, false);
        // 4. SCHEDULED today with null kickoff time (home)
        Match schedTodayNullTime = persistMatch(publishedTournament, targetTeam, opponentB,
                MatchStatus.SCHEDULED, TODAY, null, null, false);
        // 5. SCHEDULED far in the future (6 months out - no upper limit!)
        Match schedFarFuture = persistMatch(publishedTournament2, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusMonths(6), LocalTime.of(9, 0), null, false);

        // Results matches (newest first, no lower limit):
        // 1. COMPLETED today
        Match resNewest = persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.COMPLETED, TODAY, LocalTime.of(9, 0), MatchResultType.NORMAL, false);
        // 2. COMPLETED 2 years ago (away, walkover)
        Match resOldest = persistMatch(publishedTournament2, opponentB, targetTeam,
                MatchStatus.COMPLETED, TODAY.minusYears(2), LocalTime.of(15, 0), MatchResultType.WALKOVER, false);

        // Excluded matches:
        // Stale LIVE older than yesterday
        persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.LIVE, TODAY.minusDays(3), LocalTime.of(10, 0), null, false);
        // SCHEDULED earlier today (< nowTime)
        persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY, LocalTime.of(10, 0), null, false);
        // BYE (both upcoming and completed)
        persistMatch(publishedTournament, targetTeam, null,
                MatchStatus.SCHEDULED, TODAY.plusDays(1), LocalTime.of(10, 0), MatchResultType.BYE, false);
        persistMatch(publishedTournament, targetTeam, null,
                MatchStatus.COMPLETED, TODAY.minusDays(1), LocalTime.of(10, 0), MatchResultType.BYE, false);
        // CANCELLED (must appear in neither view and neither count)
        persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.CANCELLED, TODAY.plusDays(1), LocalTime.of(14, 0), null, false);
        persistMatch(publishedTournament, opponentA, targetTeam,
                MatchStatus.CANCELLED, TODAY.minusDays(1), LocalTime.of(14, 0), null, false);
        // Deleted match
        persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusDays(2), LocalTime.of(10, 0), null, true);
        // Deleted tournament
        persistMatch(deletedPublishedTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusDays(2), LocalTime.of(10, 0), null, false);
        // Unpublished draft tournaments
        persistMatch(ownDraftTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusDays(1), LocalTime.of(10, 0), null, false);
        persistMatch(otherDraftTournament, targetTeam, opponentB,
                MatchStatus.COMPLETED, TODAY.minusDays(1), LocalTime.of(10, 0), null, false);
        // Unrelated teams match
        persistMatch(publishedTournament, opponentA, opponentB,
                MatchStatus.SCHEDULED, TODAY.plusDays(1), LocalTime.of(10, 0), null, false);

        em.flush();
        em.clear();

        // Counts check
        TeamMatchCounts counts = matchRepository.countTeamMatchesPublic(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null);
        assertThat(counts.upcoming()).isEqualTo(5L);
        assertThat(counts.results()).isEqualTo(2L);

        // Upcoming ordering: LIVE/ONGOING oldest first (ongoingMatch yesterday, liveMatch today), then SCHEDULED oldest first
        Page<Match> upcomingPage0 = matchRepository.findTeamMatchesUpcomingPublic(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, PageRequest.of(0, 3));
        assertThat(upcomingPage0.getTotalElements()).isEqualTo(5L);
        assertThat(upcomingPage0.getTotalPages()).isEqualTo(2);
        assertThat(upcomingPage0.hasNext()).isTrue();
        assertThat(upcomingPage0.getContent()).extracting(Match::getId)
                .containsExactly(ongoingMatch.getId(), liveMatch.getId(), schedTodayLater.getId());

        Page<Match> upcomingPage1 = matchRepository.findTeamMatchesUpcomingPublic(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, PageRequest.of(1, 3));
        assertThat(upcomingPage1.hasNext()).isFalse();
        assertThat(upcomingPage1.getContent()).extracting(Match::getId)
                .containsExactly(schedTodayNullTime.getId(), schedFarFuture.getId());

        // Results ordering: newest first, no lower limit
        Page<Match> resultsPage = matchRepository.findTeamMatchesResultsPublic(
                targetTeam.getId(), null, PageRequest.of(0, 10));
        assertThat(resultsPage.getTotalElements()).isEqualTo(2L);
        assertThat(resultsPage.getContent()).extracting(Match::getId)
                .containsExactly(resNewest.getId(), resOldest.getId());

        // Tournament filter works on both counts and pages
        TeamMatchCounts filteredCounts = matchRepository.countTeamMatchesPublic(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, publishedTournament2.getId());
        assertThat(filteredCounts.upcoming()).isEqualTo(1L);
        assertThat(filteredCounts.results()).isEqualTo(1L);
    }

    @Test
    void adminQueries_includeOwnDrafts_excludeOtherOrganisersDrafts_andAllowAllForSuperAdmin() {
        Match pubUpcoming = persistMatch(publishedTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusDays(1), LocalTime.of(10, 0), null, false);
        Match ownDraftUpcoming = persistMatch(ownDraftTournament, targetTeam, opponentA,
                MatchStatus.SCHEDULED, TODAY.plusDays(2), LocalTime.of(10, 0), null, false);
        Match otherDraftUpcoming = persistMatch(otherDraftTournament, targetTeam, opponentB,
                MatchStatus.SCHEDULED, TODAY.plusDays(3), LocalTime.of(10, 0), null, false);
        Match ownDraftResult = persistMatch(ownDraftTournament, opponentA, targetTeam,
                MatchStatus.COMPLETED, TODAY.minusDays(1), LocalTime.of(15, 0), null, false);
        Match otherDraftResult = persistMatch(otherDraftTournament, opponentB, targetTeam,
                MatchStatus.COMPLETED, TODAY.minusDays(2), LocalTime.of(15, 0), null, false);
        // Cancelled in own draft must still be excluded
        persistMatch(ownDraftTournament, targetTeam, opponentA,
                MatchStatus.CANCELLED, TODAY.plusDays(1), LocalTime.of(11, 0), null, false);

        em.flush();
        em.clear();

        // 1. Organiser A: sees published + ownDraft, NOT otherDraft
        Set<UUID> orgADrafts = Set.of(ownDraftTournament.getId());
        TeamMatchCounts orgACounts = matchRepository.countTeamMatchesAdmin(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, false, true, orgADrafts);
        assertThat(orgACounts.upcoming()).isEqualTo(2L);
        assertThat(orgACounts.results()).isEqualTo(1L);

        List<Match> orgAUpcoming = matchRepository.findTeamMatchesUpcomingAdmin(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, false, true, orgADrafts, PageRequest.of(0, 10))
                .getContent();
        assertThat(orgAUpcoming).extracting(Match::getId)
                .containsExactly(pubUpcoming.getId(), ownDraftUpcoming.getId());

        List<Match> orgAResults = matchRepository.findTeamMatchesResultsAdmin(
                targetTeam.getId(), null, false, true, orgADrafts, PageRequest.of(0, 10))
                .getContent();
        assertThat(orgAResults).extracting(Match::getId)
                .containsExactly(ownDraftResult.getId());

        // 2. User with no draft tournaments: sees published only (sentinel avoids empty IN)
        TeamMatchCounts noDraftCounts = matchRepository.countTeamMatchesAdmin(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, false, false, SENTINEL);
        assertThat(noDraftCounts.upcoming()).isEqualTo(1L);
        assertThat(noDraftCounts.results()).isEqualTo(0L);

        // 3. Super admin (includeAllDrafts = true): sees published + ownDraft + otherDraft
        TeamMatchCounts superCounts = matchRepository.countTeamMatchesAdmin(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, true, false, SENTINEL);
        assertThat(superCounts.upcoming()).isEqualTo(3L);
        assertThat(superCounts.results()).isEqualTo(2L);

        List<Match> superUpcoming = matchRepository.findTeamMatchesUpcomingAdmin(
                targetTeam.getId(), LIVE_FROM, TODAY, NOW_TIME, null, true, false, SENTINEL, PageRequest.of(0, 10))
                .getContent();
        assertThat(superUpcoming).extracting(Match::getId)
                .containsExactly(pubUpcoming.getId(), ownDraftUpcoming.getId(), otherDraftUpcoming.getId());

        List<Match> superResults = matchRepository.findTeamMatchesResultsAdmin(
                targetTeam.getId(), null, true, false, SENTINEL, PageRequest.of(0, 10))
                .getContent();
        assertThat(superResults).extracting(Match::getId)
                .containsExactly(ownDraftResult.getId(), otherDraftResult.getId());
    }
}
