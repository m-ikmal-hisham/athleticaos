package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PlayerMatchesPageResponse;
import com.athleticaos.backend.dtos.public_api.PlayerTournamentSummaryResponse;
import com.athleticaos.backend.dtos.stats.PlayerStatsResponse;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.MatchLineup;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentFormatConfig;
import com.athleticaos.backend.enums.LineupRole;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchResultType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentFormat;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentFormatConfigRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentVenueRepository;
import com.athleticaos.backend.services.impl.PlayerMatchesServiceImpl;
import com.athleticaos.backend.services.impl.StatisticsServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@ActiveProfiles("test")
class PlayerMatchesStatsParityTest {

    @Autowired
    private TestEntityManager em;
    @Autowired
    private MatchRepository matchRepository;
    @Autowired
    private MatchEventRepository matchEventRepository;
    @Autowired
    private TournamentRepository tournamentRepository;
    @Autowired
    private MatchLineupRepository matchLineupRepository;
    @Autowired
    private TournamentFormatConfigRepository formatConfigRepository;
    @Autowired
    private TeamRepository teamRepository;
    @Autowired
    private TournamentVenueRepository venueRepository;

    private StatisticsServiceImpl statisticsService;
    private PlayerMatchesServiceImpl playerMatchesService;
    private PlayerService playerServiceMock;
    private AccessScopeService accessScopeServiceMock;

    @BeforeEach
    void setUp() {
        statisticsService = new StatisticsServiceImpl(
                matchRepository,
                matchEventRepository,
                tournamentRepository,
                matchLineupRepository,
                formatConfigRepository,
                teamRepository
        );
        playerServiceMock = Mockito.mock(PlayerService.class);
        accessScopeServiceMock = Mockito.mock(AccessScopeService.class);
        playerMatchesService = new PlayerMatchesServiceImpl(
                playerServiceMock,
                accessScopeServiceMock,
                matchLineupRepository,
                matchEventRepository,
                matchRepository,
                venueRepository,
                formatConfigRepository,
                new PublicLogoUrlResolver()
        );
    }

    @Test
    void publicSummaryTotals_matchPublicStatsTotals_andExcludeUnpublishedAndBye() {
        Organisation org = em.persist(Organisation.builder().name("Org").slug("org").orgType("CLUB").build());
        Team home = em.persist(Team.builder().name("Harimau").slug("harimau").organisation(org).category("MENS").ageGroup("SENIOR").build());
        Team away = em.persist(Team.builder().name("Lions").slug("lions").organisation(org).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder().firstName("Ali").lastName("Ahmad").email("ali@parity.test")
                .dob(LocalDate.of(1998, 1, 1)).nationality("MY").gender("MALE").build());
        Player player = em.persist(Player.builder().person(p1).slug("ali-parity").status("ACTIVE").build());

        Person p2 = em.persist(Person.builder().firstName("Bala").lastName("Subra").email("bala@parity.test")
                .dob(LocalDate.of(1999, 1, 1)).nationality("MY").gender("MALE").build());
        Player teammate = em.persist(Player.builder().person(p2).slug("bala-parity").status("ACTIVE").build());

        LocalDate base = LocalDate.of(2026, 10, 1);

        // Published tournament 1: 7s (14 min matches)
        Tournament pub7s = em.persist(Tournament.builder()
                .name("KL 7s").slug("kl-7s-p").organiserOrg(org)
                .startDate(base).endDate(base.plusDays(2)).venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());
        TournamentFormatConfig cfg7s = TournamentFormatConfig.builder()
                .tournament(pub7s).formatType(TournamentFormat.KNOCKOUT).rugbyFormat("SEVENS")
                .teamCount(8).matchDurationMinutes(14).startersCount(7).maxBenchCount(5).build();
        pub7s.addFormatConfig(cfg7s);
        em.persist(cfg7s);

        // Published tournament 2: XV (default 80 min)
        Tournament pubXV = em.persist(Tournament.builder()
                .name("League XV").slug("league-xv-p").organiserOrg(org)
                .startDate(base.minusMonths(2)).endDate(base.minusMonths(1)).venue("Padang").level("STATE")
                .isPublished(true).status(TournamentStatus.COMPLETED).deleted(false).build());

        // Unpublished draft tournament (must be excluded from public /stats AND public /matches)
        Tournament draftT = em.persist(Tournament.builder()
                .name("Secret Draft").slug("secret-draft-p").organiserOrg(org)
                .startDate(base.plusDays(10)).endDate(base.plusDays(12)).venue("Secret").level("CLUB")
                .isPublished(false).status(TournamentStatus.DRAFT).deleted(false).build());

        // Match 1 (pub7s): Starter, subbed off at 10' -> 10 mins, 1 TRY (5) + 1 CONVERSION (2) + 1 YC
        Match m1 = em.persist(Match.builder().tournament(pub7s).homeTeam(home).awayTeam(away)
                .homeScore(14).awayScore(7).status(MatchStatus.COMPLETED).matchDate(base).kickOffTime(LocalTime.of(10, 0)).build());
        em.persist(MatchLineup.builder().match(m1).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());
        em.persist(MatchEvent.builder().match(m1).team(home).player(player).eventType(MatchEventType.TRY).minute(3).build());
        em.persist(MatchEvent.builder().match(m1).team(home).player(player).eventType(MatchEventType.CONVERSION).minute(4).build());
        em.persist(MatchEvent.builder().match(m1).team(home).player(player).eventType(MatchEventType.YELLOW_CARD).minute(6).build());
        em.persist(MatchEvent.builder().match(m1).team(home).player(player).relatedPlayer(teammate).eventType(MatchEventType.SUBSTITUTION).minute(10).build());

        // Match 2 (pub7s): Bench, subbed on at 8' -> 6 mins, 1 SUPER_TRY (7)
        Match m2 = em.persist(Match.builder().tournament(pub7s).homeTeam(home).awayTeam(away)
                .homeScore(21).awayScore(0).status(MatchStatus.COMPLETED).matchDate(base.plusDays(1)).kickOffTime(LocalTime.of(11, 0)).build());
        em.persist(MatchLineup.builder().match(m2).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());
        em.persist(MatchEvent.builder().match(m2).team(home).player(teammate).relatedPlayer(player).eventType(MatchEventType.SUBSTITUTION).minute(8).build());
        em.persist(MatchEvent.builder().match(m2).team(home).player(player).eventType(MatchEventType.SUPER_TRY).minute(12).build());

        // Match 3 (pub7s): Bench DNP -> 0 mins, does NOT count as appearance
        Match m3Dnp = em.persist(Match.builder().tournament(pub7s).homeTeam(home).awayTeam(away)
                .homeScore(7).awayScore(7).status(MatchStatus.COMPLETED).matchDate(base.plusDays(2)).kickOffTime(LocalTime.of(12, 0)).build());
        em.persist(MatchLineup.builder().match(m3Dnp).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());

        // Match 4 (pubXV): Starter, red card at 60' -> 60 mins, 1 PENALTY (3) + 1 RC
        Match m4 = em.persist(Match.builder().tournament(pubXV).homeTeam(home).awayTeam(away)
                .homeScore(10).awayScore(15).status(MatchStatus.COMPLETED).matchDate(base.minusMonths(2)).kickOffTime(LocalTime.of(15, 0)).build());
        em.persist(MatchLineup.builder().match(m4).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());
        em.persist(MatchEvent.builder().match(m4).team(home).player(player).eventType(MatchEventType.PENALTY).minute(25).build());
        em.persist(MatchEvent.builder().match(m4).team(home).player(player).eventType(MatchEventType.RED_CARD).minute(60).build());

        // Match 5 (pubXV): BYE match (must be excluded from public stats & public matches)
        Match mBye = em.persist(Match.builder().tournament(pubXV).homeTeam(home).awayTeam(null)
                .resultType(MatchResultType.BYE).status(MatchStatus.COMPLETED).matchDate(base.minusMonths(1)).build());
        em.persist(MatchLineup.builder().match(mBye).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        // Match 6 (pubXV): Event-without-lineup (SUPER_TRY = 7 pts + YELLOW_CARD, NO MatchLineup row)
        // Must be counted in /stats AND in summary tries/points/yellow, NOT in appearances/minutes/match list
        Match mNoLineup = em.persist(Match.builder().tournament(pubXV).homeTeam(home).awayTeam(away)
                .homeScore(12).awayScore(5).status(MatchStatus.COMPLETED).matchDate(base.minusMonths(2).plusDays(3)).build());
        em.persist(MatchEvent.builder().match(mNoLineup).team(home).player(player).eventType(MatchEventType.SUPER_TRY).minute(40).build());
        em.persist(MatchEvent.builder().match(mNoLineup).team(home).player(player).eventType(MatchEventType.YELLOW_CARD).minute(55).build());

        // Match 7 (draftT): Unpublished draft (must be excluded from public stats & public matches, included in admin)
        Match mDraft = em.persist(Match.builder().tournament(draftT).homeTeam(home).awayTeam(away)
                .homeScore(30).awayScore(0).status(MatchStatus.COMPLETED).matchDate(base.plusDays(10)).build());
        em.persist(MatchLineup.builder().match(mDraft).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());
        em.persist(MatchEvent.builder().match(mDraft).team(home).player(player).eventType(MatchEventType.TRY).minute(15).build());

        em.flush();
        em.clear();

        when(playerServiceMock.getPlayerById(player.getId()))
                .thenReturn(PlayerResponse.builder().id(player.getId()).slug(player.getSlug()).build());

        PlayerStatsResponse publicStats = statisticsService.getPublicPlayerStats(player.getId(), null);
        PlayerMatchesPageResponse publicHistory = playerMatchesService.getPublicPlayerMatches(
                player.getId().toString(), null, 0, 10);

        int sumApps = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::appearances).sum();
        int sumTries = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::tries).sum();
        int sumPoints = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::points).sum();
        int sumMinutes = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::minutes).sum();
        int sumYellow = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::yellowCards).sum();
        int sumRed = publicHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::redCards).sum();

        // Exact expected values (excluding BYE and unpublished draft, including mNoLineup events):
        // apps = 3 (m1, m2, m4; m3 is DNP; mNoLineup has no lineup),
        // tries = 3 (m1 TRY + m2 SUPER_TRY + mNoLineup SUPER_TRY),
        // points = 5+2 + 7 + 3 + 7 = 24,
        // minutes = 10 + 6 + 0 + 60 = 76,
        // yellow = 2 (m1 + mNoLineup), red = 1 (m4)
        assertThat(publicStats.matchesPlayed()).isEqualTo(3);
        assertThat(publicStats.tries()).isEqualTo(3);
        assertThat(publicStats.totalPoints()).isEqualTo(24);
        assertThat(publicStats.totalMinutesPlayed()).isEqualTo(76);
        assertThat(publicStats.yellowCards()).isEqualTo(2);
        assertThat(publicStats.redCards()).isEqualTo(1);

        assertThat(sumApps).isEqualTo(publicStats.matchesPlayed());
        assertThat(sumTries).isEqualTo(publicStats.tries());
        assertThat(sumPoints).isEqualTo(publicStats.totalPoints());
        assertThat(sumMinutes).isEqualTo(publicStats.totalMinutesPlayed());
        assertThat(sumYellow).isEqualTo(publicStats.yellowCards());
        assertThat(sumRed).isEqualTo(publicStats.redCards());

        // Match list stays strictly lineup-based: m1, m2, m3Dnp, m4 (4 items; mNoLineup not listed)
        assertThat(publicHistory.totalElements()).isEqualTo(4);
        assertThat(publicHistory.items()).extracting(i -> i.matchId())
                .doesNotContain(mNoLineup.getId());

        // Summary ordered newest tournament first (pub7s then pubXV; draftT excluded)
        assertThat(publicHistory.summary()).extracting(PlayerTournamentSummaryResponse::tournamentId)
                .containsExactly(pub7s.getId(), pubXV.getId());
    }

    @Test
    void publicAndAdminStats_respectMatchStatus_forScheduledCancelledLiveAndCompleted() {
        Organisation org = em.persist(Organisation.builder().name("Org S").slug("org-s").orgType("CLUB").build());
        Team home = em.persist(Team.builder().name("Harimau").slug("harimau-s").organisation(org).category("MENS").ageGroup("SENIOR").build());
        Team away = em.persist(Team.builder().name("Lions").slug("lions-s").organisation(org).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder().firstName("Ali").lastName("Ahmad").email("ali-status@parity.test")
                .dob(LocalDate.of(1998, 1, 1)).nationality("MY").gender("MALE").build());
        Player player = em.persist(Player.builder().person(p1).slug("ali-status").status("ACTIVE").build());

        Person p2 = em.persist(Person.builder().firstName("Bala").lastName("Subra").email("bala-status@parity.test")
                .dob(LocalDate.of(1999, 1, 1)).nationality("MY").gender("MALE").build());
        Player teammate = em.persist(Player.builder().person(p2).slug("bala-status").status("ACTIVE").build());

        LocalDate base = LocalDate.of(2026, 11, 1);

        Tournament activeT = em.persist(Tournament.builder()
                .name("Active Cup").slug("active-cup").organiserOrg(org)
                .startDate(base).endDate(base.plusDays(10)).venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.LIVE).deleted(false).build());

        // Tournament with ONLY a scheduled match -> must NOT appear in public summary
        Tournament upcomingOnlyT = em.persist(Tournament.builder()
                .name("Upcoming Cup").slug("upcoming-cup").organiserOrg(org)
                .startDate(base.plusMonths(1)).endDate(base.plusMonths(1).plusDays(2)).venue("Field").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());

        // 1. COMPLETED starter -> 1 app, 80 mins
        Match mCompleted = em.persist(Match.builder().tournament(activeT).homeTeam(home).awayTeam(away)
                .homeScore(21).awayScore(7).status(MatchStatus.COMPLETED).matchDate(base).kickOffTime(LocalTime.of(10, 0)).build());
        em.persist(MatchLineup.builder().match(mCompleted).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        // 2. LIVE starter -> 1 app, 0 mins, not DNP, minutesPlayed="-"
        Match mLiveStarter = em.persist(Match.builder().tournament(activeT).homeTeam(home).awayTeam(away)
                .status(MatchStatus.LIVE).matchDate(base.plusDays(1)).kickOffTime(LocalTime.of(10, 0)).build());
        em.persist(MatchLineup.builder().match(mLiveStarter).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        // 3. ONGOING bench subbed on -> 1 app, 0 mins, not DNP, minutesPlayed="-"
        Match mOngoingSubOn = em.persist(Match.builder().tournament(activeT).homeTeam(home).awayTeam(away)
                .status(MatchStatus.ONGOING).matchDate(base.plusDays(2)).kickOffTime(LocalTime.of(10, 0)).build());
        em.persist(MatchLineup.builder().match(mOngoingSubOn).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());
        em.persist(MatchEvent.builder().match(mOngoingSubOn).team(home).player(teammate).relatedPlayer(player)
                .eventType(MatchEventType.SUBSTITUTION).minute(30).build());

        // 4. LIVE unused bench -> 0 app, 0 mins, not DNP, minutesPlayed="-"
        Match mLiveUnusedBench = em.persist(Match.builder().tournament(activeT).homeTeam(home).awayTeam(away)
                .status(MatchStatus.LIVE).matchDate(base.plusDays(3)).kickOffTime(LocalTime.of(10, 0)).build());
        em.persist(MatchLineup.builder().match(mLiveUnusedBench).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());

        // 5. SCHEDULED starter (in upcomingOnlyT) with stray event -> 0 app, 0 mins; excluded from public, kept in admin
        Match mScheduled = em.persist(Match.builder().tournament(upcomingOnlyT).homeTeam(home).awayTeam(away)
                .status(MatchStatus.SCHEDULED).matchDate(base.plusMonths(1)).kickOffTime(LocalTime.of(15, 0)).build());
        em.persist(MatchLineup.builder().match(mScheduled).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());
        em.persist(MatchEvent.builder().match(mScheduled).team(home).player(player)
                .eventType(MatchEventType.TRY).minute(10).build());

        // 6. CANCELLED starter -> 0 app, 0 mins; excluded from public, kept in admin
        Match mCancelled = em.persist(Match.builder().tournament(activeT).homeTeam(home).awayTeam(away)
                .status(MatchStatus.CANCELLED).matchDate(base.plusDays(4)).kickOffTime(LocalTime.of(15, 0)).build());
        em.persist(MatchLineup.builder().match(mCancelled).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        em.flush();
        em.clear();

        when(playerServiceMock.getPlayerById(player.getId()))
                .thenReturn(PlayerResponse.builder().id(player.getId()).slug(player.getSlug()).build());
        when(playerServiceMock.getPlayerInScope(player.getId().toString()))
                .thenReturn(PlayerResponse.builder().id(player.getId()).slug(player.getSlug()).build());
        when(accessScopeServiceMock.getOrganiserOrAssignedTournamentIds()).thenReturn(null);

        // Public assertions
        PlayerStatsResponse pubStats = statisticsService.getPublicPlayerStats(player.getId(), null);
        PlayerMatchesPageResponse pubHistory = playerMatchesService.getPublicPlayerMatches(
                player.getId().toString(), null, 0, 10);

        // Expected started matches: mCompleted (1 app, 80m), mLiveStarter (1 app, 0m), mOngoingSubOn (1 app, 0m), mLiveUnusedBench (0 app, 0m)
        assertThat(pubStats.matchesPlayed()).isEqualTo(3);
        assertThat(pubStats.totalMinutesPlayed()).isEqualTo(80);
        assertThat(pubStats.tries()).isEqualTo(0); // stray try on SCHEDULED match excluded from public
        assertThat(pubStats.recentMatches()).hasSize(4);
        assertThat(pubStats.recentMatches().stream()
                .filter(m -> m.matchId().equals(mLiveStarter.getId())).findFirst().orElseThrow().minutesPlayed())
                .isEqualTo("-");
        assertThat(pubStats.recentMatches().stream()
                .filter(m -> m.matchId().equals(mLiveUnusedBench.getId())).findFirst().orElseThrow().minutesPlayed())
                .isEqualTo("-");

        assertThat(pubHistory.totalElements()).isEqualTo(4);
        assertThat(pubHistory.summary()).extracting(PlayerTournamentSummaryResponse::tournamentId)
                .containsExactly(activeT.getId()); // upcomingOnlyT excluded
        assertThat(pubHistory.summary().get(0).appearances()).isEqualTo(3);
        assertThat(pubHistory.summary().get(0).minutes()).isEqualTo(80);
        assertThat(pubHistory.items()).allSatisfy(item -> {
            if (!"COMPLETED".equals(item.status())) {
                assertThat(item.minutes()).isEqualTo(0);
                assertThat(item.didNotPlay()).isFalse();
            }
        });

        // Admin assertions: scheduled & cancelled stay in list with 0 mins, not DNP, 0 appearances; stray event kept
        PlayerStatsResponse adminStats = statisticsService.getPlayerStatsAcrossTournaments(player.getId());
        PlayerMatchesPageResponse adminHistory = playerMatchesService.getAdminPlayerMatches(
                player.getId(), null, 0, 10);

        assertThat(adminStats.matchesPlayed()).isEqualTo(3);
        assertThat(adminStats.totalMinutesPlayed()).isEqualTo(80);
        assertThat(adminStats.tries()).isEqualTo(1);
        assertThat(adminStats.recentMatches()).hasSize(6);
        assertThat(adminStats.recentMatches().stream()
                .filter(m -> m.matchId().equals(mScheduled.getId())).findFirst().orElseThrow().minutesPlayed())
                .isEqualTo("-");

        assertThat(adminHistory.totalElements()).isEqualTo(6);
        int adminSumApps = adminHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::appearances).sum();
        int adminSumMins = adminHistory.summary().stream().mapToInt(PlayerTournamentSummaryResponse::minutes).sum();
        assertThat(adminSumApps).isEqualTo(3);
        assertThat(adminSumMins).isEqualTo(80);
    }

    @Test
    void publicPlayerStats_keepsCurrentTeamName_whenOnlyLineupIsScheduled() {
        Organisation org = em.persist(Organisation.builder().name("Org T").slug("org-t").orgType("CLUB").build());
        Team harimau = em.persist(Team.builder().name("Harimau").slug("harimau-t").organisation(org).category("MENS").ageGroup("SENIOR").build());
        Team lions = em.persist(Team.builder().name("Lions").slug("lions-t").organisation(org).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder().firstName("Zaki").lastName("Noor").email("zaki@parity.test")
                .dob(LocalDate.of(2000, 2, 2)).nationality("MY").gender("MALE").build());
        Player player = em.persist(Player.builder().person(p1).slug("zaki-noor").status("ACTIVE").build());

        Tournament pubT = em.persist(Tournament.builder()
                .name("Next Cup").slug("next-cup").organiserOrg(org)
                .startDate(LocalDate.of(2026, 12, 1)).endDate(LocalDate.of(2026, 12, 3)).venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.PUBLISHED).deleted(false).build());

        Match scheduled = em.persist(Match.builder().tournament(pubT).homeTeam(harimau).awayTeam(lions)
                .status(MatchStatus.SCHEDULED).matchDate(LocalDate.of(2026, 12, 1)).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(scheduled).team(harimau).player(player).role(LineupRole.STARTER).isStarter(true).build());
        em.flush();
        em.clear();

        PlayerStatsResponse pubStats = statisticsService.getPublicPlayerStats(player.getId(), null);

        assertThat(pubStats.firstName()).isEqualTo("Zaki");
        assertThat(pubStats.lastName()).isEqualTo("Noor");
        assertThat(pubStats.teamName()).isEqualTo("Harimau");
        assertThat(pubStats.matchesPlayed()).isEqualTo(0);
        assertThat(pubStats.totalMinutesPlayed()).isEqualTo(0);
        assertThat(pubStats.recentMatches()).isEmpty();
    }

    @Test
    void completedMatch_lastMinuteSubAndNullMinuteSub_countAsAppearanceWithZeroMinutes() {
        Organisation org = em.persist(Organisation.builder().name("Org Sub").slug("org-sub").orgType("CLUB").build());
        Team home = em.persist(Team.builder().name("Harimau").slug("harimau-sub").organisation(org).category("MENS").ageGroup("SENIOR").build());
        Team away = em.persist(Team.builder().name("Lions").slug("lions-sub").organisation(org).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder().firstName("Farid").lastName("Ali").email("farid@parity.test")
                .dob(LocalDate.of(1999, 4, 4)).nationality("MY").gender("MALE").build());
        Player player = em.persist(Player.builder().person(p1).slug("farid-ali").status("ACTIVE").build());

        Person p2 = em.persist(Person.builder().firstName("Hafiz").lastName("Zain").email("hafiz@parity.test")
                .dob(LocalDate.of(1999, 5, 5)).nationality("MY").gender("MALE").build());
        Player teammate = em.persist(Player.builder().person(p2).slug("hafiz-zain").status("ACTIVE").build());

        LocalDate base = LocalDate.of(2026, 10, 10);
        Tournament pubXV = em.persist(Tournament.builder()
                .name("Sub Cup XV").slug("sub-cup-xv").organiserOrg(org)
                .startDate(base).endDate(base.plusDays(2)).venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.COMPLETED).deleted(false).build());

        // Match 1: Bench subbed on at minute 80 of 80-min match -> 1 app, 0 mins, not DNP
        Match mLastMin = em.persist(Match.builder().tournament(pubXV).homeTeam(home).awayTeam(away)
                .homeScore(15).awayScore(10).status(MatchStatus.COMPLETED).matchDate(base).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(mLastMin).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());
        em.persist(MatchEvent.builder().match(mLastMin).team(home).player(teammate).relatedPlayer(player)
                .eventType(MatchEventType.SUBSTITUTION).minute(80).build());

        // Match 2: Bench subbed on with minute == null -> 1 app, 0 mins, not DNP
        Match mNullMin = em.persist(Match.builder().tournament(pubXV).homeTeam(home).awayTeam(away)
                .homeScore(20).awayScore(12).status(MatchStatus.COMPLETED).matchDate(base.plusDays(1)).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(mNullMin).team(home).player(player).role(LineupRole.BENCH).isStarter(false).build());
        em.persist(MatchEvent.builder().match(mNullMin).team(home).player(teammate).relatedPlayer(player)
                .eventType(MatchEventType.SUBSTITUTION).minute(null).build());

        em.flush();
        em.clear();

        when(playerServiceMock.getPlayerById(player.getId()))
                .thenReturn(PlayerResponse.builder().id(player.getId()).slug(player.getSlug()).build());

        PlayerStatsResponse pubStats = statisticsService.getPublicPlayerStats(player.getId(), null);
        PlayerMatchesPageResponse pubHistory = playerMatchesService.getPublicPlayerMatches(
                player.getId().toString(), null, 0, 10);

        assertThat(pubStats.matchesPlayed()).isEqualTo(2);
        assertThat(pubStats.totalMinutesPlayed()).isEqualTo(0);
        assertThat(pubStats.recentMatches()).allSatisfy(m -> assertThat(m.minutesPlayed()).isNotEqualTo("DNP"));

        assertThat(pubHistory.summary()).hasSize(1);
        assertThat(pubHistory.summary().get(0).appearances()).isEqualTo(2);
        assertThat(pubHistory.summary().get(0).minutes()).isEqualTo(0);
        assertThat(pubHistory.items()).hasSize(2);
        assertThat(pubHistory.items()).allSatisfy(item -> {
            assertThat(item.minutes()).isEqualTo(0);
            assertThat(item.didNotPlay()).isFalse();
        });
    }

    @Test
    void completedWalkover_givesZeroAppearancesAndMinutes_butStaysListedWithOutcomeAndSummaryDates() {
        Organisation org = em.persist(Organisation.builder().name("Org WO").slug("org-wo").orgType("CLUB").build());
        Team home = em.persist(Team.builder().name("Harimau").slug("harimau-wo").organisation(org).category("MENS").ageGroup("SENIOR").build());
        Team away = em.persist(Team.builder().name("Lions").slug("lions-wo").organisation(org).category("MENS").ageGroup("SENIOR").build());

        Person p1 = em.persist(Person.builder().firstName("Imran").lastName("Hadi").email("imran@parity.test")
                .dob(LocalDate.of(1998, 6, 6)).nationality("MY").gender("MALE").build());
        Player player = em.persist(Player.builder().person(p1).slug("imran-hadi").status("ACTIVE").build());

        LocalDate d1 = LocalDate.of(2026, 9, 1);
        LocalDate d2 = LocalDate.of(2026, 9, 5);
        LocalDate d3 = LocalDate.of(2026, 9, 10);

        Tournament pubT = em.persist(Tournament.builder()
                .name("Walkover Cup").slug("walkover-cup").organiserOrg(org)
                .startDate(d1).endDate(d3).venue("Stadium").level("NATIONAL")
                .isPublished(true).status(TournamentStatus.COMPLETED).deleted(false).build());

        // 1. NORMAL completed match -> 1 app, 80 mins
        Match mNormal = em.persist(Match.builder().tournament(pubT).homeTeam(home).awayTeam(away)
                .homeScore(21).awayScore(7).resultType(MatchResultType.NORMAL)
                .status(MatchStatus.COMPLETED).matchDate(d1).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(mNormal).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        // 2. null resultType completed match -> 1 app, 80 mins
        Match mNullType = em.persist(Match.builder().tournament(pubT).homeTeam(home).awayTeam(away)
                .homeScore(14).awayScore(10).resultType(null)
                .status(MatchStatus.COMPLETED).matchDate(d2).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(mNullType).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        // 3. WALKOVER completed match with saved starter -> 0 apps, 0 mins, didNotPlay=false, minutesPlayed="-",
        //    still in public list, count, summary dates (lastMatchDate = d3), and outcome = "W"
        Match mWalkover = em.persist(Match.builder().tournament(pubT).homeTeam(home).awayTeam(away)
                .resultType(MatchResultType.WALKOVER).winnerTeam(home)
                .status(MatchStatus.COMPLETED).matchDate(d3).kickOffTime(LocalTime.of(14, 0)).build());
        em.persist(MatchLineup.builder().match(mWalkover).team(home).player(player).role(LineupRole.STARTER).isStarter(true).build());

        em.flush();
        em.clear();

        when(playerServiceMock.getPlayerById(player.getId()))
                .thenReturn(PlayerResponse.builder().id(player.getId()).slug(player.getSlug()).build());

        PlayerStatsResponse pubStats = statisticsService.getPublicPlayerStats(player.getId(), null);
        PlayerMatchesPageResponse pubHistory = playerMatchesService.getPublicPlayerMatches(
                player.getId().toString(), null, 0, 10);

        // Older stats: 2 appearances (NORMAL + null), 160 mins; walkover shows "-"
        assertThat(pubStats.matchesPlayed()).isEqualTo(2);
        assertThat(pubStats.totalMinutesPlayed()).isEqualTo(160);
        assertThat(pubStats.recentMatches()).hasSize(3);
        assertThat(pubStats.recentMatches().stream()
                .filter(m -> m.matchId().equals(mWalkover.getId())).findFirst().orElseThrow().minutesPlayed())
                .isEqualTo("-");

        // Public match list & summary: walkover stays listed with W outcome, 0 mins, didNotPlay=false, and summary date d3
        assertThat(pubHistory.totalElements()).isEqualTo(3);
        var walkoverItem = pubHistory.items().stream()
                .filter(i -> i.matchId().equals(mWalkover.getId())).findFirst().orElseThrow();
        assertThat(walkoverItem.outcome()).isEqualTo("W");
        assertThat(walkoverItem.minutes()).isEqualTo(0);
        assertThat(walkoverItem.didNotPlay()).isFalse();

        assertThat(pubHistory.summary()).hasSize(1);
        PlayerTournamentSummaryResponse summary = pubHistory.summary().get(0);
        assertThat(summary.appearances()).isEqualTo(2);
        assertThat(summary.minutes()).isEqualTo(160);
        assertThat(summary.firstMatchDate()).isEqualTo(d1);
        assertThat(summary.lastMatchDate()).isEqualTo(d3);
    }
}
