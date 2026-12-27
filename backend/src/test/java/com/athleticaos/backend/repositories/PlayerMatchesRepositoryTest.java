package com.athleticaos.backend.repositories;

import com.athleticaos.backend.dtos.stats.PlayerCareerEventRow;
import com.athleticaos.backend.dtos.stats.PlayerCareerLineupRow;
import com.athleticaos.backend.dtos.stats.PlayerMatchEventRow;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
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
class PlayerMatchesRepositoryTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private MatchLineupRepository matchLineupRepository;

    @Autowired
    private MatchEventRepository matchEventRepository;

    private static final LocalDate BASE_DATE = LocalDate.of(2026, 10, 24);
    private static final Set<UUID> SENTINEL = Set.of(new UUID(0L, 0L));

    private Player targetPlayer;
    private Player otherPlayer;
    private Team teamA;
    private Team teamB;
    private Tournament publishedT1;
    private Tournament publishedT2;
    private Tournament ownDraftT;
    private Tournament otherDraftT;
    private Tournament deletedPublishedT;

    @BeforeEach
    void setUp() {
        Organisation orgA = em.persist(Organisation.builder()
                .name("Org A").slug("org-a").orgType("CLUB").build());
        Organisation orgB = em.persist(Organisation.builder()
                .name("Org B").slug("org-b").orgType("CLUB").build());

        teamA = em.persist(Team.builder()
                .name("Harimau").slug("harimau").organisation(orgA).category("MENS").ageGroup("SENIOR").build());
        teamB = em.persist(Team.builder()
                .name("Lions").slug("lions").organisation(orgB).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder()
                .firstName("Ali").lastName("Ahmad").email("ali@example.test")
                .dob(LocalDate.of(1998, 5, 10)).nationality("MY").gender("MALE").build());
        targetPlayer = em.persist(Player.builder().person(p1).slug("ali-ahmad").status("ACTIVE").build());

        Person p2 = em.persist(Person.builder()
                .firstName("Bala").lastName("Subra").email("bala@example.test")
                .dob(LocalDate.of(1999, 3, 12)).nationality("MY").gender("MALE").build());
        otherPlayer = em.persist(Player.builder().person(p2).slug("bala-subra").status("ACTIVE").build());

        publishedT1 = em.persist(Tournament.builder()
                .name("KL 7s").slug("kl-7s").organiserOrg(orgA)
                .startDate(BASE_DATE.minusDays(5)).endDate(BASE_DATE.plusDays(5))
                .venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());

        publishedT2 = em.persist(Tournament.builder()
                .name("Penang 10s").slug("penang-10s").organiserOrg(orgB)
                .startDate(BASE_DATE.minusYears(1)).endDate(BASE_DATE.minusYears(1).plusDays(2))
                .venue("Padang").level("STATE")
                .isPublished(true).status(TournamentStatus.COMPLETED).deleted(false).build());

        ownDraftT = em.persist(Tournament.builder()
                .name("Own Draft").slug("own-draft").organiserOrg(orgA)
                .startDate(BASE_DATE).endDate(BASE_DATE.plusDays(3))
                .venue("Draft Field").level("CLUB")
                .isPublished(false).status(TournamentStatus.DRAFT).deleted(false).build());

        otherDraftT = em.persist(Tournament.builder()
                .name("Other Draft").slug("other-draft").organiserOrg(orgB)
                .startDate(BASE_DATE).endDate(BASE_DATE.plusDays(3))
                .venue("Secret Field").level("CLUB")
                .isPublished(false).status(TournamentStatus.DRAFT).deleted(false).build());

        deletedPublishedT = em.persist(Tournament.builder()
                .name("Deleted Pub").slug("deleted-pub").organiserOrg(orgA)
                .startDate(BASE_DATE).endDate(BASE_DATE.plusDays(3))
                .venue("Old Field").level("CLUB")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(true).build());
    }

    private Match persistMatchWithLineup(
            Tournament t, LocalDate date, LocalTime time,
            MatchResultType resultType, boolean deleted, LineupRole role) {
        return persistMatchWithLineup(t, date, time, resultType, deleted, role, MatchStatus.COMPLETED);
    }

    private Match persistMatchWithLineup(
            Tournament t, LocalDate date, LocalTime time,
            MatchResultType resultType, boolean deleted, LineupRole role, MatchStatus status) {
        Match m = em.persist(Match.builder()
                .tournament(t)
                .homeTeam(teamA)
                .awayTeam(teamB)
                .status(status)
                .homeScore(status == MatchStatus.COMPLETED ? 21 : null)
                .awayScore(status == MatchStatus.COMPLETED ? 14 : null)
                .matchDate(date)
                .kickOffTime(time)
                .resultType(resultType)
                .deleted(deleted)
                .build());
        em.persist(MatchLineup.builder()
                .match(m)
                .team(teamA)
                .player(targetPlayer)
                .role(role)
                .isStarter(role == LineupRole.STARTER)
                .build());
        return m;
    }

    @Test
    void publicQueries_enforcePublishedOrderingPagingByeAndDeletedExclusion() {
        Match newest = persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(16, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        Match earlierSameDay = persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(11, 0), null, false, LineupRole.BENCH);
        Match older = persistMatchWithLineup(publishedT2, BASE_DATE.minusYears(1), LocalTime.of(15, 0), MatchResultType.WALKOVER, false, LineupRole.STARTER);

        // Excluded from public:
        persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(17, 0), MatchResultType.BYE, false, LineupRole.STARTER);
        persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(18, 0), MatchResultType.NORMAL, true, LineupRole.STARTER);
        persistMatchWithLineup(ownDraftT, BASE_DATE.plusDays(1), LocalTime.of(12, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        persistMatchWithLineup(deletedPublishedT, BASE_DATE.plusDays(1), LocalTime.of(13, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        em.flush();
        em.clear();

        Page<MatchLineup> page0 = matchLineupRepository.findPlayerMatchHistoryPublic(
                targetPlayer.getId(), null, PageRequest.of(0, 2));
        assertThat(page0.getTotalElements()).isEqualTo(3);
        assertThat(page0.getTotalPages()).isEqualTo(2);
        assertThat(page0.hasNext()).isTrue();
        assertThat(page0.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(newest.getId(), earlierSameDay.getId());

        Page<MatchLineup> page1 = matchLineupRepository.findPlayerMatchHistoryPublic(
                targetPlayer.getId(), null, PageRequest.of(1, 2));
        assertThat(page1.hasNext()).isFalse();
        assertThat(page1.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(older.getId());

        // Filter by tournamentId
        Page<MatchLineup> filtered = matchLineupRepository.findPlayerMatchHistoryPublic(
                targetPlayer.getId(), publishedT2.getId(), PageRequest.of(0, 10));
        assertThat(filtered.getTotalElements()).isEqualTo(1);
        assertThat(filtered.getContent().get(0).getMatch().getId()).isEqualTo(older.getId());

        // Career thin projection
        List<PlayerCareerLineupRow> career = matchLineupRepository.findCareerLineupsPublic(targetPlayer.getId());
        assertThat(career).extracting(PlayerCareerLineupRow::matchId)
                .containsExactlyInAnyOrder(newest.getId(), earlierSameDay.getId(), older.getId());
    }

    @Test
    void adminQueries_includeOwnDraftsOnly_andSuperAdminSeesAllDrafts() {
        Match pub = persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        Match ownDraft = persistMatchWithLineup(ownDraftT, BASE_DATE.plusDays(1), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        Match otherDraft = persistMatchWithLineup(otherDraftT, BASE_DATE.plusDays(2), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        // Always excluded:
        persistMatchWithLineup(deletedPublishedT, BASE_DATE.plusDays(3), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER);
        persistMatchWithLineup(ownDraftT, BASE_DATE.plusDays(3), LocalTime.of(11, 0), MatchResultType.BYE, false, LineupRole.STARTER);
        em.flush();
        em.clear();

        // Org A admin: published + ownDraft, NOT otherDraft
        Page<MatchLineup> orgAdminPage = matchLineupRepository.findPlayerMatchHistoryAdmin(
                targetPlayer.getId(), null, false, true, Set.of(ownDraftT.getId()), PageRequest.of(0, 10));
        assertThat(orgAdminPage.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(ownDraft.getId(), pub.getId());

        // Admin with no draft scope: published only
        Page<MatchLineup> noDraftAdminPage = matchLineupRepository.findPlayerMatchHistoryAdmin(
                targetPlayer.getId(), null, false, false, SENTINEL, PageRequest.of(0, 10));
        assertThat(noDraftAdminPage.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(pub.getId());

        // Super admin: published + ownDraft + otherDraft
        Page<MatchLineup> superAdminPage = matchLineupRepository.findPlayerMatchHistoryAdmin(
                targetPlayer.getId(), null, true, false, SENTINEL, PageRequest.of(0, 10));
        assertThat(superAdminPage.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(otherDraft.getId(), ownDraft.getId(), pub.getId());

        List<PlayerCareerLineupRow> orgAdminCareer = matchLineupRepository.findCareerLineupsAdmin(
                targetPlayer.getId(), false, true, Set.of(ownDraftT.getId()));
        assertThat(orgAdminCareer).extracting(PlayerCareerLineupRow::matchId)
                .containsExactlyInAnyOrder(ownDraft.getId(), pub.getId());
    }

    @Test
    void findPlayerEventRowsByMatchIdIn_returnsPrimaryAndSubOnEventsOnly() {
        Match m = persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(15, 0), MatchResultType.NORMAL, false, LineupRole.BENCH);
        // Sub on: otherPlayer off, targetPlayer on
        em.persist(MatchEvent.builder().match(m).team(teamA).player(otherPlayer).relatedPlayer(targetPlayer)
                .eventType(MatchEventType.SUBSTITUTION).minute(50).build());
        // Try by targetPlayer
        em.persist(MatchEvent.builder().match(m).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.TRY).minute(65).build());
        // Unrelated try by otherPlayer (must not be returned)
        em.persist(MatchEvent.builder().match(m).team(teamA).player(otherPlayer)
                .eventType(MatchEventType.TRY).minute(10).build());
        em.flush();
        em.clear();

        List<PlayerMatchEventRow> rows = matchEventRepository.findPlayerEventRowsByMatchIdIn(
                targetPlayer.getId(), Set.of(m.getId()));
        assertThat(rows).hasSize(2);
        assertThat(rows).extracting(PlayerMatchEventRow::eventType)
                .containsExactlyInAnyOrder(MatchEventType.SUBSTITUTION, MatchEventType.TRY);
    }

    @Test
    void findCareerEvents_includesEventWithoutLineup_andEnforcesVisibility() {
        // Match in publishedT1 with NO lineup for targetPlayer
        Match pubNoLineup = em.persist(Match.builder()
                .tournament(publishedT1).homeTeam(teamA).awayTeam(teamB)
                .status(MatchStatus.COMPLETED).matchDate(BASE_DATE).build());
        em.persist(MatchEvent.builder().match(pubNoLineup).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.SUPER_TRY).minute(10).build());

        // Match in ownDraftT with NO lineup
        Match draftNoLineup = em.persist(Match.builder()
                .tournament(ownDraftT).homeTeam(teamA).awayTeam(teamB)
                .status(MatchStatus.COMPLETED).matchDate(BASE_DATE).build());
        em.persist(MatchEvent.builder().match(draftNoLineup).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.TRY).minute(20).build());

        // Excluded: BYE match event
        Match byeMatch = em.persist(Match.builder()
                .tournament(publishedT1).homeTeam(teamA).awayTeam(null)
                .resultType(MatchResultType.BYE).status(MatchStatus.COMPLETED).matchDate(BASE_DATE).build());
        em.persist(MatchEvent.builder().match(byeMatch).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.TRY).minute(5).build());

        em.flush();
        em.clear();

        List<PlayerCareerEventRow> pubEvents = matchEventRepository.findCareerEventsPublic(targetPlayer.getId());
        assertThat(pubEvents).hasSize(1);
        assertThat(pubEvents.get(0).tournamentId()).isEqualTo(publishedT1.getId());
        assertThat(pubEvents.get(0).eventType()).isEqualTo(MatchEventType.SUPER_TRY);

        List<PlayerCareerEventRow> adminEvents = matchEventRepository.findCareerEventsAdmin(
                targetPlayer.getId(), false, true, Set.of(ownDraftT.getId()));
        assertThat(adminEvents).hasSize(2);
        assertThat(adminEvents).extracting(PlayerCareerEventRow::eventType)
                .containsExactlyInAnyOrder(MatchEventType.SUPER_TRY, MatchEventType.TRY);
    }

    @Test
    void publicQueries_excludeScheduledAndCancelled_whileAdminIncludesThem_andPagingCountsStartedOnly() {
        Match completed1 = persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(2), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        Match ongoing = persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(1), LocalTime.of(11, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.ONGOING);
        Match live = persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(12, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.LIVE);
        Match scheduled = persistMatchWithLineup(publishedT1, BASE_DATE.plusDays(1), LocalTime.of(13, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.SCHEDULED);
        Match cancelled = persistMatchWithLineup(publishedT1, BASE_DATE.plusDays(2), LocalTime.of(14, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.CANCELLED);

        // Events on both started and unstarted matches
        em.persist(MatchEvent.builder().match(completed1).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.TRY).minute(10).build());
        em.persist(MatchEvent.builder().match(scheduled).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.TRY).minute(5).build());
        em.persist(MatchEvent.builder().match(cancelled).team(teamA).player(targetPlayer)
                .eventType(MatchEventType.YELLOW_CARD).minute(8).build());
        em.flush();
        em.clear();

        // Public paging: 3 started matches with page size 2 -> totalElements=3, totalPages=2
        Page<MatchLineup> pubPage0 = matchLineupRepository.findPlayerMatchHistoryPublic(
                targetPlayer.getId(), null, PageRequest.of(0, 2));
        assertThat(pubPage0.getTotalElements()).isEqualTo(3);
        assertThat(pubPage0.getTotalPages()).isEqualTo(2);
        assertThat(pubPage0.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(live.getId(), ongoing.getId());

        Page<MatchLineup> pubPage1 = matchLineupRepository.findPlayerMatchHistoryPublic(
                targetPlayer.getId(), null, PageRequest.of(1, 2));
        assertThat(pubPage1.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(completed1.getId());

        // Public career lineups & events exclude scheduled and cancelled
        List<PlayerCareerLineupRow> pubCareer = matchLineupRepository.findCareerLineupsPublic(targetPlayer.getId());
        assertThat(pubCareer).extracting(PlayerCareerLineupRow::matchId)
                .containsExactlyInAnyOrder(completed1.getId(), ongoing.getId(), live.getId());

        List<PlayerCareerEventRow> pubCareerEvents = matchEventRepository.findCareerEventsPublic(targetPlayer.getId());
        assertThat(pubCareerEvents).hasSize(1);
        assertThat(pubCareerEvents.get(0).eventType()).isEqualTo(MatchEventType.TRY);

        List<MatchEvent> pubEvents = matchEventRepository.findPublicByPlayerId(targetPlayer.getId());
        assertThat(pubEvents).hasSize(1);
        assertThat(pubEvents.get(0).getMatch().getId()).isEqualTo(completed1.getId());

        // MatchLineupRepository.findPublicByPlayerId stays unfiltered by status (for team resolution in computePlayerStats)
        List<MatchLineup> pubLineupsUnfiltered = matchLineupRepository.findPublicByPlayerId(targetPlayer.getId());
        assertThat(pubLineupsUnfiltered).extracting(l -> l.getMatch().getId())
                .containsExactlyInAnyOrder(completed1.getId(), ongoing.getId(), live.getId(), scheduled.getId(), cancelled.getId());

        // Admin queries keep scheduled and cancelled
        Page<MatchLineup> adminPage = matchLineupRepository.findPlayerMatchHistoryAdmin(
                targetPlayer.getId(), null, false, false, SENTINEL, PageRequest.of(0, 10));
        assertThat(adminPage.getTotalElements()).isEqualTo(5);
        assertThat(adminPage.getContent()).extracting(l -> l.getMatch().getId())
                .containsExactly(cancelled.getId(), scheduled.getId(), live.getId(), ongoing.getId(), completed1.getId());

        List<PlayerCareerLineupRow> adminCareer = matchLineupRepository.findCareerLineupsAdmin(
                targetPlayer.getId(), false, false, SENTINEL);
        assertThat(adminCareer).hasSize(5);

        List<PlayerCareerEventRow> adminCareerEvents = matchEventRepository.findCareerEventsAdmin(
                targetPlayer.getId(), false, false, SENTINEL);
        assertThat(adminCareerEvents).hasSize(3);
    }

    @Test
    void countAppearancesByTeam_ignoresScheduledAndCancelled_andCountsStartedMatches() {
        persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(2), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(1), LocalTime.of(11, 0), MatchResultType.NORMAL, false, LineupRole.BENCH, MatchStatus.LIVE);
        persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(12, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.ONGOING);
        persistMatchWithLineup(publishedT1, BASE_DATE.plusDays(1), LocalTime.of(13, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.SCHEDULED);
        persistMatchWithLineup(publishedT1, BASE_DATE.plusDays(2), LocalTime.of(14, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.CANCELLED);
        em.flush();
        em.clear();

        List<Object[]> byTeam = matchLineupRepository.countAppearancesByTeamId(teamA.getId());
        assertThat(byTeam).hasSize(1);
        assertThat(byTeam.get(0)[0]).isEqualTo(targetPlayer.getId());
        assertThat(((Number) byTeam.get(0)[1]).longValue()).isEqualTo(3L);

        List<Object[]> byTeamAndTournament = matchLineupRepository.countAppearancesByTeamIdAndTournamentId(
                teamA.getId(), publishedT1.getId());
        assertThat(byTeamAndTournament).hasSize(1);
        assertThat(byTeamAndTournament.get(0)[0]).isEqualTo(targetPlayer.getId());
        assertThat(((Number) byTeamAndTournament.get(0)[1]).longValue()).isEqualTo(3L);
    }

    @Test
    void countAppearancesByTeam_excludesWalkoverAndBye_andCountsNullAndNormal() {
        persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(3), LocalTime.of(10, 0), MatchResultType.NORMAL, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(2), LocalTime.of(11, 0), null, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        persistMatchWithLineup(publishedT1, BASE_DATE.minusDays(1), LocalTime.of(12, 0), MatchResultType.WALKOVER, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        persistMatchWithLineup(publishedT1, BASE_DATE, LocalTime.of(13, 0), MatchResultType.BYE, false, LineupRole.STARTER, MatchStatus.COMPLETED);
        em.flush();
        em.clear();

        List<Object[]> byTeam = matchLineupRepository.countAppearancesByTeamId(teamA.getId());
        assertThat(byTeam).hasSize(1);
        assertThat(((Number) byTeam.get(0)[1]).longValue()).isEqualTo(2L);

        List<Object[]> byTeamAndTournament = matchLineupRepository.countAppearancesByTeamIdAndTournamentId(
                teamA.getId(), publishedT1.getId());
        assertThat(byTeamAndTournament).hasSize(1);
        assertThat(((Number) byTeamAndTournament.get(0)[1]).longValue()).isEqualTo(2L);
    }
}
