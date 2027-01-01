package com.athleticaos.backend.controllers;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.player.PlayerResponse;
import com.athleticaos.backend.dtos.public_api.PublicPlayerListItemResponse;
import com.athleticaos.backend.dtos.public_api.PublicTeamDetailResponse;
import com.athleticaos.backend.dtos.public_api.PublicTeamSummaryResponse;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.TournamentCategory;
import com.athleticaos.backend.entities.TournamentPlayer;
import com.athleticaos.backend.entities.TournamentTeam;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.repositories.*;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import com.athleticaos.backend.services.PlayerTeamService;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.TeamService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = {PublicProfileController.class, PlayerController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@SuppressWarnings("null")
public class PublicDirectoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TeamService teamService;

    @MockitoBean
    private PlayerService playerService;

    @MockitoBean
    private PlayerMatchesService playerMatchesService;

    @MockitoBean
    private PlayerTeamRepository playerTeamRepository;

    @MockitoBean
    private MatchLineupRepository matchLineupRepository;

    @MockitoBean
    private StatisticsService statisticsService;

    @MockitoBean
    private TournamentTeamRepository tournamentTeamRepository;

    @MockitoBean
    private PlayerTeamService playerTeamService;

    @MockitoBean
    private TournamentPlayerRepository tournamentPlayerRepository;

    @MockitoBean
    private TeamRepository teamRepository;

    @MockitoBean
    private PlayerRepository playerRepository;

    @MockitoBean
    private OrganisationRepository organisationRepository;

    @MockitoBean
    private AuditLogger auditLogger;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @BeforeEach
    void setUp() throws Exception {
        org.mockito.Mockito.doAnswer(invocation -> {
            jakarta.servlet.FilterChain chain = invocation.getArgument(2);
            chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
    }

    @Test
    @DisplayName("GET /api/public/players without page parameter returns JSON array (legacy backwards compatibility)")
    void getPublicPlayers_unpaged_returnsJsonArray() throws Exception {
        Person person = Person.builder().firstName("Ali").lastName("Ahmad").state("Selangor").build();
        Player player = Player.builder().id(UUID.randomUUID()).slug("ali-ahmad").person(person).build();

        when(playerRepository.findAllWithPersonByDeletedFalseOrderByCreatedAtDesc())
                .thenReturn(List.of(player));

        mockMvc.perform(get("/api/public/players"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", isA(List.class)))
                .andExpect(jsonPath("$[0].firstName").value("Ali"))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("GET /api/public/players with page parameter returns PublicPageResponse object")
    void getPublicPlayers_paged_returnsPageEnvelope() throws Exception {
        Person person = Person.builder().firstName("Ali").lastName("Ahmad").state("Selangor").build();
        Player player = Player.builder().id(UUID.randomUUID()).slug("ali-ahmad").person(person).build();

        when(playerRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(player), org.springframework.data.domain.PageRequest.of(0, 24), 1));

        mockMvc.perform(get("/api/public/players").param("page", "0").param("size", "24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", isA(List.class)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(24))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.hasNext").value(false))
                .andExpect(jsonPath("$.items[0].firstName").value("Ali"))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("GET /api/public/teams without page parameter returns JSON array")
    void getPublicTeams_unpaged_returnsJsonArray() throws Exception {
        Team team = Team.builder().id(UUID.randomUUID()).name("Kuala Lumpur RFC").slug("kl-rfc").state("Kuala Lumpur").build();
        when(teamRepository.findAllActiveWithOrganisation()).thenReturn(List.of(team));

        mockMvc.perform(get("/api/public/teams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", isA(List.class)))
                .andExpect(jsonPath("$[0].name").value("Kuala Lumpur RFC"))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("GET /api/public/teams with page parameter returns PublicPageResponse object")
    void getPublicTeams_paged_returnsPageEnvelope() throws Exception {
        Team team = Team.builder().id(UUID.randomUUID()).name("Kuala Lumpur RFC").slug("kl-rfc").state("Kuala Lumpur").build();
        when(teamRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(team), org.springframework.data.domain.PageRequest.of(0, 24), 1));

        mockMvc.perform(get("/api/public/teams").param("page", "0").param("size", "24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", isA(List.class)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(24))
                .andExpect(jsonPath("$.totalItems").value(1))
                .andExpect(jsonPath("$.items[0].name").value("Kuala Lumpur RFC"))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("/api/public/players/filters resolves to filter options, not /players/{idOrSlug}")
    void getPublicPlayerFilters_resolvesToFiltersEndpoint() throws Exception {
        when(playerRepository.findDistinctStatesOfActivePlayers()).thenReturn(List.of("Selangor", "Johor"));
        when(playerTeamRepository.findDistinctActivePositions()).thenReturn(List.of("Prop", "Hooker"));

        mockMvc.perform(get("/api/public/players/filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.states", contains("Johor", "Selangor")))
                .andExpect(jsonPath("$.positions", contains("Hooker", "Prop")))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("/api/public/teams/filters resolves to filter options, not /teams/{idOrSlug}")
    void getPublicTeamFilters_resolvesToFiltersEndpoint() throws Exception {
        when(teamRepository.findDistinctStatesOfActiveTeams()).thenReturn(List.of("Penang", "Kedah"));
        when(teamRepository.findDistinctCategoriesOfActiveTeams()).thenReturn(List.of("MENS", "WOMENS"));

        mockMvc.perform(get("/api/public/teams/filters"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.states", contains("Kedah", "Penang")))
                .andExpect(jsonPath("$.categories", contains("MENS", "WOMENS")))
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("Public list has public Cache-Control; authenticated /api/v1 endpoint keeps no-cache/no-store")
    @WithMockUser(roles = "PLAYER")
    void securityCacheHeaders_distinguishPublicFromV1() throws Exception {
        UUID playerId = UUID.randomUUID();
        when(playerService.getPlayerInScope(playerId.toString()))
                .thenReturn(PlayerResponse.builder().id(playerId).build());

        // Authenticated v1 endpoint should have no-cache, no-store
        mockMvc.perform(get("/api/v1/players/{idOrSlug}", playerId))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-cache")))
                .andExpect(header().string("Cache-Control", containsString("no-store")));

        // Public endpoint should have public Cache-Control
        when(playerRepository.findAllWithPersonByDeletedFalseOrderByCreatedAtDesc())
                .thenReturn(List.of());

        mockMvc.perform(get("/api/public/players"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "public, max-age=30, stale-while-revalidate=120"));
    }

    @Test
    @DisplayName("GET /api/public/teams returns teamType and countryCode and filters unpaged by teamType and countryCode")
    void getPublicTeams_filtersByTeamTypeAndCountryCode() throws Exception {
        Team sgNational = Team.builder()
                .id(UUID.randomUUID())
                .name("Singapore XV")
                .slug("singapore-xv")
                .teamType(com.athleticaos.backend.enums.TeamType.NATIONAL)
                .countryCode("SG")
                .build();
        Team myClub = Team.builder()
                .id(UUID.randomUUID())
                .name("KL Tigers")
                .slug("kl-tigers")
                .teamType(com.athleticaos.backend.enums.TeamType.CLUB)
                .countryCode("MY")
                .build();

        when(teamRepository.findAllActiveWithOrganisation()).thenReturn(List.of(sgNational, myClub));

        mockMvc.perform(get("/api/public/teams")
                        .param("teamType", "NATIONAL")
                        .param("countryCode", "SG"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Singapore XV"))
                .andExpect(jsonPath("$[0].teamType").value("NATIONAL"))
                .andExpect(jsonPath("$[0].countryCode").value("SG"));
    }

    @Test
    @DisplayName("GET /api/public/teams rejects invalid teamType or countryCode with 400")
    void getPublicTeams_rejectsInvalidFilters() throws Exception {
        mockMvc.perform(get("/api/public/teams").param("teamType", "INVALID"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/public/teams").param("countryCode", "MYS"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /api/public/teams?tournamentId= deduplicates a team entered in two categories in original order without calling entity equals/hashCode/toString")
    void getPublicTeams_withTournamentId_deduplicatesByIdPreservingOrderWithoutEntityHashCode() throws Exception {
        UUID tournamentId = UUID.randomUUID();
        Tournament tournament = Tournament.builder()
                .id(tournamentId)
                .name("National 7s")
                .isPublished(true)
                .deleted(false)
                .status(TournamentStatus.PUBLISHED)
                .build();

        TournamentCategory catOpen = TournamentCategory.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Men's Open")
                .build();
        TournamentCategory catSevens = TournamentCategory.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Men's 7s")
                .build();

        Organisation lazyParent = new NoEntityObjectMethodsOrganisation(UUID.randomUUID(), "Parent Union", null);
        Organisation org1 = new NoEntityObjectMethodsOrganisation(UUID.randomUUID(), "Alpha Org", lazyParent);
        Organisation org2 = new NoEntityObjectMethodsOrganisation(UUID.randomUUID(), "Beta Org", null);
        Organisation org3 = new NoEntityObjectMethodsOrganisation(UUID.randomUUID(), "Gamma Org", null);

        UUID team1Id = UUID.randomUUID();
        UUID team2Id = UUID.randomUUID();
        UUID team3Id = UUID.randomUUID();

        Team team1FirstEntry = new NoEntityObjectMethodsTeam(team1Id, "Alpha RFC", "alpha-rfc", org1);
        Team team2Entry = new NoEntityObjectMethodsTeam(team2Id, "Beta RFC", "beta-rfc", org2);
        Team team1SecondEntry = new NoEntityObjectMethodsTeam(team1Id, "Alpha RFC", "alpha-rfc", org1);
        Team team3Entry = new NoEntityObjectMethodsTeam(team3Id, "Gamma RFC", "gamma-rfc", org3);

        List<TournamentTeam> entries = List.of(
                TournamentTeam.builder().id(UUID.randomUUID()).tournament(tournament).category(catOpen).team(team1FirstEntry).isActive(true).deleted(false).build(),
                TournamentTeam.builder().id(UUID.randomUUID()).tournament(tournament).category(catOpen).team(team2Entry).isActive(true).deleted(false).build(),
                TournamentTeam.builder().id(UUID.randomUUID()).tournament(tournament).category(catSevens).team(team1SecondEntry).isActive(true).deleted(false).build(),
                TournamentTeam.builder().id(UUID.randomUUID()).tournament(tournament).category(catSevens).team(team3Entry).isActive(true).deleted(false).build()
        );

        when(tournamentTeamRepository.findPublicByTournamentIdWithTeamAndOrganisation(tournamentId))
                .thenReturn(entries);
        when(playerTeamRepository.countActivePlayersGroupedByTeam()).thenReturn(List.of());
        when(tournamentTeamRepository.findActiveTournamentsGroupedByTeam()).thenReturn(List.of());

        mockMvc.perform(get("/api/public/teams").param("tournamentId", tournamentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[0].id").value(team1Id.toString()))
                .andExpect(jsonPath("$[0].name").value("Alpha RFC"))
                .andExpect(jsonPath("$[0].organisationName").value("Alpha Org"))
                .andExpect(jsonPath("$[1].id").value(team2Id.toString()))
                .andExpect(jsonPath("$[1].name").value("Beta RFC"))
                .andExpect(jsonPath("$[2].id").value(team3Id.toString()))
                .andExpect(jsonPath("$[2].name").value("Gamma RFC"));
    }

    @Test
    @DisplayName("GET /api/public/players?tournamentId= deduplicates by player ID in original order without calling Player equals/hashCode/toString")
    void getPublicPlayers_withTournamentId_deduplicatesByIdPreservingOrderWithoutEntityHashCode() throws Exception {
        UUID tournamentId = UUID.randomUUID();
        Tournament tournament = Tournament.builder()
                .id(tournamentId)
                .name("National 7s")
                .isPublished(true)
                .deleted(false)
                .status(TournamentStatus.PUBLISHED)
                .build();

        UUID player1Id = UUID.randomUUID();
        UUID player2Id = UUID.randomUUID();

        Person person1 = Person.builder().firstName("Ali").lastName("Ahmad").state("Selangor").build();
        Person person2 = Person.builder().firstName("Bala").lastName("Subra").state("Johor").build();

        Player player1First = new NoEntityObjectMethodsPlayer(player1Id, "ali-ahmad", person1);
        Player player2 = new NoEntityObjectMethodsPlayer(player2Id, "bala-subra", person2);
        Player player1Second = new NoEntityObjectMethodsPlayer(player1Id, "ali-ahmad", person1);

        List<TournamentPlayer> entries = List.of(
                TournamentPlayer.builder().id(UUID.randomUUID()).tournament(tournament).player(player1First).isActive(true).build(),
                TournamentPlayer.builder().id(UUID.randomUUID()).tournament(tournament).player(player2).isActive(true).build(),
                TournamentPlayer.builder().id(UUID.randomUUID()).tournament(tournament).player(player1Second).isActive(true).build()
        );

        when(tournamentPlayerRepository.findPublicByTournamentIdAndIsActiveTrueWithPlayerAndPerson(tournamentId))
                .thenReturn(entries);
        when(playerTeamRepository.findByPlayerIdInAndIsActiveTrue(any())).thenReturn(List.of());
        when(tournamentPlayerRepository.countActiveTournamentsGroupedByPlayerIds(any())).thenReturn(List.of());

        mockMvc.perform(get("/api/public/players").param("tournamentId", tournamentId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(player1Id.toString()))
                .andExpect(jsonPath("$[0].firstName").value("Ali"))
                .andExpect(jsonPath("$[1].id").value(player2Id.toString()))
                .andExpect(jsonPath("$[1].firstName").value("Bala"));
    }

    private static final class NoEntityObjectMethodsOrganisation extends Organisation {
        NoEntityObjectMethodsOrganisation(UUID id, String name, Organisation parentOrg) {
            setId(id);
            setName(name);
            setParentOrg(parentOrg);
            setStatus("Active");
            setDeleted(false);
        }

        @Override
        public boolean equals(Object o) {
            throw new AssertionError("Organisation.equals must not be called");
        }

        @Override
        public int hashCode() {
            throw new AssertionError("Organisation.hashCode must not be called");
        }

        @Override
        public String toString() {
            throw new AssertionError("Organisation.toString must not be called");
        }
    }

    private static final class NoEntityObjectMethodsTeam extends Team {
        NoEntityObjectMethodsTeam(UUID id, String name, String slug, Organisation organisation) {
            setId(id);
            setName(name);
            setSlug(slug);
            setOrganisation(organisation);
            setStatus("Active");
        }

        @Override
        public boolean equals(Object o) {
            throw new AssertionError("Team.equals must not be called");
        }

        @Override
        public int hashCode() {
            throw new AssertionError("Team.hashCode must not be called");
        }

        @Override
        public String toString() {
            throw new AssertionError("Team.toString must not be called");
        }
    }

    private static final class NoEntityObjectMethodsPlayer extends Player {
        NoEntityObjectMethodsPlayer(UUID id, String slug, Person person) {
            setId(id);
            setSlug(slug);
            setPerson(person);
            setDeleted(false);
        }

        @Override
        public boolean equals(Object o) {
            throw new AssertionError("Player.equals must not be called");
        }

        @Override
        public int hashCode() {
            throw new AssertionError("Player.hashCode must not be called");
        }

        @Override
        public String toString() {
            throw new AssertionError("Player.toString must not be called");
        }
    }
}
