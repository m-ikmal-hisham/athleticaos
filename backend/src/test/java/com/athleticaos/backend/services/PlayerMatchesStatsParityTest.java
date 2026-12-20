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
}
