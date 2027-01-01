package com.athleticaos.backend.controllers;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.exceptions.GlobalExceptionHandler;
import com.athleticaos.backend.repositories.MatchLineupRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.repositories.PlayerTeamRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentPlayerRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.security.JwtAuthenticationFilter;
import com.athleticaos.backend.security.SecurityConfig;
import com.athleticaos.backend.services.PlayerMatchesService;
import com.athleticaos.backend.services.PlayerService;
import com.athleticaos.backend.services.PlayerTeamService;
import com.athleticaos.backend.services.StatisticsService;
import com.athleticaos.backend.services.TeamService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PublicProfileController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@SuppressWarnings("null")
class PublicTeamOwnLogoTest {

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
    void getPublicTeamDetail_doesNotIncludeOwnLogoUrl() throws Exception {
        UUID teamId = UUID.randomUUID();
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("KL Rugby")
                .logoUrl("/api/v1/uploads/org.png")
                .status("ACTIVE")
                .deleted(false)
                .build();
        TeamResponse teamResponse = TeamResponse.builder()
                .id(teamId)
                .organisationId(orgId)
                .organisationName("KL Rugby")
                .slug("kl-tigers")
                .name("KL Tigers")
                .logoUrl("/api/v1/uploads/team.png")
                .ownLogoUrl("/api/v1/uploads/team.png")
                .status("Active")
                .build();
        Team teamEntity = Team.builder()
                .id(teamId)
                .name("KL Tigers")
                .slug("kl-tigers")
                .logoUrl("/api/v1/uploads/team.png")
                .organisation(org)
                .status("Active")
                .build();

        when(teamService.getTeamBySlug("kl-tigers")).thenReturn(teamResponse);
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(List.of());
        when(tournamentTeamRepository.findActiveTournamentsByTeamId(teamId)).thenReturn(List.of());
        when(organisationRepository.findByIdWithParentOrg(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.findAll()).thenReturn(List.of(org));
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(teamEntity));

        mockMvc.perform(get("/api/public/teams/{idOrSlug}", "kl-tigers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("KL Tigers"))
                .andExpect(jsonPath("$.ownLogoUrl").doesNotExist());
    }

    @Test
    void getPublicTeams_unpagedAndPaged_doNotIncludeOwnLogoUrl() throws Exception {
        Organisation org = Organisation.builder()
                .id(UUID.randomUUID())
                .name("KL Rugby")
                .logoUrl("/api/v1/uploads/org.png")
                .status("ACTIVE")
                .deleted(false)
                .build();
        Team team = Team.builder()
                .id(UUID.randomUUID())
                .name("KL Tigers")
                .slug("kl-tigers")
                .logoUrl("/api/v1/uploads/team.png")
                .organisation(org)
                .status("Active")
                .build();

        when(teamRepository.findAllActiveWithOrganisation()).thenReturn(List.of(team));
        when(teamRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(team), PageRequest.of(0, 24), 1));

        mockMvc.perform(get("/api/public/teams"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("KL Tigers"))
                .andExpect(jsonPath("$[0].ownLogoUrl").doesNotExist());

        mockMvc.perform(get("/api/public/teams").param("page", "0").param("size", "24"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("KL Tigers"))
                .andExpect(jsonPath("$.items[0].ownLogoUrl").doesNotExist());
    }
}
