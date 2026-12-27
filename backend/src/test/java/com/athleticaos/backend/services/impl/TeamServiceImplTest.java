package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.dtos.playerteam.PlayerInTeamDTO;
import com.athleticaos.backend.dtos.team.PersonSummaryDTO;
import com.athleticaos.backend.dtos.team.TeamResponse;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.OrganisationPerson;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.repositories.OrganisationPersonRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TeamStaffRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.PlayerTeamService;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
class TeamServiceImplTest {

    @Mock
    private TeamRepository teamRepository;
    @Mock
    private PlayerTeamService playerTeamService;
    @Mock
    private OrganisationPersonRepository organisationPersonRepository;
    @Mock
    private TeamStaffRepository teamStaffRepository;
    @Mock
    private TournamentTeamRepository tournamentTeamRepository;
    @Mock
    private AccessScopeService accessScopeService;
    @Mock
    private com.athleticaos.backend.repositories.OrganisationRepository organisationRepository;
    @Mock
    private com.athleticaos.backend.repositories.PersonRepository personRepository;
    @Mock
    private com.athleticaos.backend.repositories.StaffRoleRepository staffRoleRepository;
    @Mock
    private com.athleticaos.backend.audit.AuditLogger auditLogger;
    @Mock
    private com.athleticaos.backend.services.UserService userService;
    @Mock
    private jakarta.persistence.EntityManager entityManager;

    @InjectMocks
    private TeamServiceImpl teamService;

    private UUID teamId;
    private String slug;
    private Team team;
    private Organisation org;

    @BeforeEach
    void setUp() {
        teamId = UUID.randomUUID();
        slug = "team-alpha";
        org = Organisation.builder().id(UUID.randomUUID()).name("Org Alpha").build();
        team = Team.builder()
                .id(teamId)
                .name("Team Alpha")
                .slug(slug)
                .organisation(org)
                .category("MENS")
                .ageGroup("SENIOR")
                .status("Active")
                .build();
        lenient().when(tournamentTeamRepository.findActiveTournamentsByTeamId(any()))
                .thenReturn(Collections.emptyList());
        lenient().when(accessScopeService.isTeamInScope(any())).thenReturn(true);
        lenient().when(accessScopeService.isOrganisationInScope(any())).thenReturn(true);
        lenient().when(accessScopeService.isPersonInScope(any())).thenReturn(true);
    }

    // R1: getTeamByIdInScope
    @Test
    void getTeamByIdInScope_whenInScope_returnsResponse() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse response = teamService.getTeamByIdInScope(teamId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(teamId);
        assertThat(response.getName()).isEqualTo("Team Alpha");
    }

    @Test
    void getTeamByIdInScope_whenOutOfScope_throws404ExactMessage() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> teamService.getTeamByIdInScope(teamId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");
    }

    @Test
    void getTeamByIdInScope_whenMissing_throws404ExactMessage() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamService.getTeamByIdInScope(teamId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");
    }

    @Test
    void getTeamByIdInScope_whenSuperAdmin_returnsResponse() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse response = teamService.getTeamByIdInScope(teamId);

        assertThat(response).isNotNull();
        assertThat(response.getId()).isEqualTo(teamId);
    }

    // R1: getTeamBySlugInScope
    @Test
    void getTeamBySlugInScope_whenInScope_returnsResponse() {
        when(teamRepository.findBySlug(slug)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse response = teamService.getTeamBySlugInScope(slug);

        assertThat(response).isNotNull();
        assertThat(response.getSlug()).isEqualTo(slug);
    }

    @Test
    void getTeamBySlugInScope_whenOutOfScope_throws404WithExactSlugMessage() {
        when(teamRepository.findBySlug(slug)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> teamService.getTeamBySlugInScope(slug))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found with slug: " + slug);
    }

    @Test
    void getTeamBySlugInScope_whenMissing_throws404WithExactSlugMessage() {
        when(teamRepository.findBySlug(slug)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamService.getTeamBySlugInScope(slug))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found with slug: " + slug);
    }

    // R2: getPlayersByTeamInScope
    @Test
    void getPlayersByTeamInScope_whenInScope_returnsRoster() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        PlayerInTeamDTO player = PlayerInTeamDTO.builder().playerId(UUID.randomUUID()).firstName("Player").lastName("A").email("player.a@example.test").build();
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(List.of(player));

        List<PlayerInTeamDTO> result = teamService.getPlayersByTeamInScope(teamId, null);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getEmail()).isEqualTo("player.a@example.test");
    }

    @Test
    void getPlayersByTeamInScope_whenOutOfScope_returnsEmptyList() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        List<PlayerInTeamDTO> result = teamService.getPlayersByTeamInScope(teamId, null);

        assertThat(result).isEmpty();
    }

    @Test
    void getPlayersByTeamInScope_whenMissingTeam_returnsEmptyList() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.empty());

        List<PlayerInTeamDTO> result = teamService.getPlayersByTeamInScope(teamId, null);

        assertThat(result).isEmpty();
    }

    // R3: getAvailablePersonsForStaffInScope
    @Test
    void getAvailablePersonsForStaffInScope_whenInScope_returnsStaffList() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        Person person = new Person();
        person.setId(UUID.randomUUID());
        person.setFirstName("Staff");
        person.setLastName("Member");
        person.setEmail("staff.a@example.test");
        person.setRegistrationNo("AOS-900001");
        OrganisationPerson op = OrganisationPerson.builder().organisation(org).person(person).build();
        when(organisationPersonRepository.findByOrganisationIdOrHierarchy(org.getId())).thenReturn(List.of(op));

        List<PersonSummaryDTO> result = teamService.getAvailablePersonsForStaffInScope(teamId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getRegistrationNo()).isEqualTo("AOS-900001");
        assertThat(result.get(0).getEmail()).isEqualTo("staff.a@example.test");
    }

    @Test
    void getAvailablePersonsForStaffInScope_whenOutOfScope_throws404ExactMessage() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> teamService.getAvailablePersonsForStaffInScope(teamId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");
    }

    @Test
    void getAvailablePersonsForStaffInScope_whenMissingTeam_throws404ExactMessage() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> teamService.getAvailablePersonsForStaffInScope(teamId))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");
    }

    // W4: createTeam scope tests
    @Test
    void createTeam_whenOrganisationOutOfScope_throwsNotFoundWithExactMessageAndNeverSaves() {
        when(organisationRepository.findById(org.getId())).thenReturn(Optional.of(org));
        when(accessScopeService.isOrganisationInScope(org.getId())).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        com.athleticaos.backend.dtos.team.TeamCreateRequest request = new com.athleticaos.backend.dtos.team.TeamCreateRequest();
        request.setOrganisationId(org.getId());
        request.setName("New Team");

        assertThatThrownBy(() -> teamService.createTeam(request, null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Organisation not found");

        verify(teamRepository, never()).save(any());
        verify(auditLogger, never()).logTeamCreated(any(), any());
    }

    // W4: deleteTeam scope tests
    @Test
    void deleteTeam_whenTeamOutOfScope_throwsNotFoundWithExactMessageAndNeverDeletes() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> teamService.deleteTeam(teamId, null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");

        verify(teamRepository, never()).delete(any(Team.class));
        verify(auditLogger, never()).logTeamDeleted(any(), any());
    }

    // W5: addTeamStaff scope tests
    @Test
    void addTeamStaff_whenTeamOutOfScope_throwsNotFoundWithExactMessageAndNeverSaves() {
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        com.athleticaos.backend.dtos.team.AddTeamStaffRequest request = new com.athleticaos.backend.dtos.team.AddTeamStaffRequest();
        request.setPersonId(UUID.randomUUID());
        request.setStaffRoleId(1);

        assertThatThrownBy(() -> teamService.addTeamStaff(teamId, request, null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");

        verify(personRepository, never()).findById(any());
        verify(teamStaffRepository, never()).save(any());
    }

    @Test
    void addTeamStaff_whenPersonOutOfScope_throwsNotFoundWithExactMessageAndNeverSaves() {
        UUID personId = UUID.randomUUID();
        Person person = Person.builder().id(personId).firstName("Staff").lastName("One").build();
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        when(personRepository.findById(personId)).thenReturn(Optional.of(person));
        when(accessScopeService.isPersonInScope(personId)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        com.athleticaos.backend.dtos.team.AddTeamStaffRequest request = new com.athleticaos.backend.dtos.team.AddTeamStaffRequest();
        request.setPersonId(personId);
        request.setStaffRoleId(1);

        assertThatThrownBy(() -> teamService.addTeamStaff(teamId, request, null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Person not found");

        verify(staffRoleRepository, never()).findById(any());
        verify(teamStaffRepository, never()).save(any());
    }

    // W5: removeTeamStaff scope tests
    @Test
    void removeTeamStaff_whenTeamOutOfScope_throwsNotFoundWithExactMessageAndNeverDeletes() {
        UUID staffAssignmentId = UUID.randomUUID();
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        assertThatThrownBy(() -> teamService.removeTeamStaff(teamId, staffAssignmentId, null))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Team not found");

        verify(teamStaffRepository, never()).findById(any());
        verify(teamStaffRepository, never()).delete(any());
    }

    @Test
    void removeTeamStaff_whenStaffNotBelongingToTeam_throwsIllegalArgument() {
        UUID staffAssignmentId = UUID.randomUUID();
        UUID otherTeamId = UUID.randomUUID();
        Team otherTeam = Team.builder().id(otherTeamId).name("Other Team").build();
        com.athleticaos.backend.entities.TeamStaff teamStaff = com.athleticaos.backend.entities.TeamStaff.builder()
                .id(staffAssignmentId)
                .team(otherTeam)
                .build();

        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(accessScopeService.isTeamInScope(team)).thenReturn(true);
        when(teamStaffRepository.findById(staffAssignmentId)).thenReturn(Optional.of(teamStaff));

        assertThatThrownBy(() -> teamService.removeTeamStaff(teamId, staffAssignmentId, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Staff does not belong to this team");

        verify(teamStaffRepository, never()).delete(any());
    }

    @Test
    void getAllTeams_whenTeamInMultipleTournaments_returnsTournamentsInSummary() {
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
        when(teamRepository.findAllWithOrganisation()).thenReturn(List.of(team));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.entities.Tournament tourn1 = com.athleticaos.backend.entities.Tournament.builder()
                .id(UUID.randomUUID()).name("Tournament 1").build();
        com.athleticaos.backend.entities.Tournament tourn2 = com.athleticaos.backend.entities.Tournament.builder()
                .id(UUID.randomUUID()).name("Tournament 2").build();

        when(tournamentTeamRepository.findActiveTournamentsForTeamIds(List.of(teamId)))
                .thenReturn(List.of(
                        new Object[]{teamId, tourn1},
                        new Object[]{teamId, tourn2}
                ));

        List<TeamResponse> result = teamService.getAllTeams(null);

        assertThat(result).hasSize(1);
        TeamResponse response = result.get(0);
        assertThat(response.getId()).isEqualTo(teamId);
        assertThat(response.getTournaments()).hasSize(2);
        assertThat(response.getTournaments()).extracting(TeamResponse.TournamentSummary::getName)
                .containsExactly("Tournament 1", "Tournament 2");
    }

    @Test
    void getTeamOptions_whenSuperAdmin_seesAllSorted() {
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
        Team teamB = Team.builder().id(UUID.randomUUID()).name("Bravo Team").organisation(org).category("MENS").build();
        Team teamA = Team.builder().id(UUID.randomUUID()).name("Alpha Team").organisation(org).category("WOMENS").build();
        when(teamRepository.findAllWithOrganisation()).thenReturn(List.of(teamB, teamA));

        var options = teamService.getTeamOptions(null);

        assertThat(options).hasSize(2);
        assertThat(options.get(0).getName()).isEqualTo("Alpha Team");
        assertThat(options.get(1).getName()).isEqualTo("Bravo Team");
        verify(teamRepository).findAllWithOrganisation();
    }

    @Test
    void getTeamOptions_whenOrgAdmin_seesOnlyOwnHierarchy() {
        UUID userOrgId = org.getId();
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(java.util.Set.of(userOrgId));
        when(teamRepository.findByOrganisation_IdInWithOrganisation(java.util.Set.of(userOrgId))).thenReturn(List.of(team));

        var options = teamService.getTeamOptions(null);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getId()).isEqualTo(teamId);
        assertThat(options.get(0).getName()).isEqualTo("Team Alpha");
        verify(teamRepository).findByOrganisation_IdInWithOrganisation(java.util.Set.of(userOrgId));
    }

    @Test
    void getTeamOptions_withOrganisationId_resolvesHierarchy() {
        UUID parentOrgId = UUID.randomUUID();
        UUID childOrgId = UUID.randomUUID();
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
        when(organisationRepository.findByParentOrgId(parentOrgId)).thenReturn(List.of(
                Organisation.builder().id(childOrgId).build()
        ));
        when(organisationRepository.findByParentOrgId(childOrgId)).thenReturn(Collections.emptyList());
        when(teamRepository.findByOrganisation_IdInWithOrganisation(java.util.Set.of(parentOrgId, childOrgId)))
                .thenReturn(List.of(team));

        var options = teamService.getTeamOptions(parentOrgId);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getId()).isEqualTo(teamId);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void getTeamCategoryCounts_mergesMixedCaseCategories() {
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
        jakarta.persistence.criteria.CriteriaBuilder cb = mock(jakarta.persistence.criteria.CriteriaBuilder.class);
        jakarta.persistence.criteria.CriteriaQuery cq = mock(jakarta.persistence.criteria.CriteriaQuery.class);
        jakarta.persistence.criteria.Root root = mock(jakarta.persistence.criteria.Root.class);
        jakarta.persistence.criteria.Path path = mock(jakarta.persistence.criteria.Path.class);
        jakarta.persistence.TypedQuery query = mock(jakarta.persistence.TypedQuery.class);

        when(entityManager.getCriteriaBuilder()).thenReturn(cb);
        when(cb.createQuery(Object[].class)).thenReturn(cq);
        when(cq.from(Team.class)).thenReturn(root);
        when(root.get("category")).thenReturn(path);
        when(entityManager.createQuery(cq)).thenReturn(query);

        List<Object[]> rows = List.of(
                new Object[]{"Men", 3L},
                new Object[]{"MEN", 5L},
                new Object[]{"Women", 4L},
                new Object[]{"  women ", 2L}
        );
        when(query.getResultList()).thenReturn(rows);

        Map<String, Long> counts = teamService.getTeamCategoryCounts(null, null, null, null, null);

        assertThat(counts.get("MEN")).isEqualTo(8L);
        assertThat(counts.get("WOMEN")).isEqualTo(6L);
        assertThat(counts.get("ALL")).isEqualTo(14L);
        assertThat(counts).doesNotContainKey("Men");
        assertThat(counts).doesNotContainKey("Women");
    }

    @Test
    void createTeam_whenTeamTypeAndCountryCodeMissing_defaultsToClubAndOrgCountry() {
        Organisation sgOrg = Organisation.builder().id(UUID.randomUUID()).name("Singapore Rugby").countryCode("SG").build();
        when(organisationRepository.findById(sgOrg.getId())).thenReturn(Optional.of(sgOrg));
        when(teamRepository.existsBySlug(any())).thenReturn(false);
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> {
            Team t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });
        when(playerTeamService.getTeamRoster(any(), any())).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamCreateRequest request = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                .organisationId(sgOrg.getId())
                .name("Singapore Barbarians")
                .category("MENS")
                .ageGroup("SENIOR")
                .build();

        TeamResponse response = teamService.createTeam(request, null);

        assertThat(response.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.CLUB);
        assertThat(response.getCountryCode()).isEqualTo("SG");
    }

    @Test
    void createTeam_whenOrgHasNoCountryCode_defaultsCountryToMY() {
        Organisation noCountryOrg = Organisation.builder().id(UUID.randomUUID()).name("Local Club").countryCode(null).build();
        when(organisationRepository.findById(noCountryOrg.getId())).thenReturn(Optional.of(noCountryOrg));
        when(teamRepository.existsBySlug(any())).thenReturn(false);
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> {
            Team t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });
        when(playerTeamService.getTeamRoster(any(), any())).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamCreateRequest request = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                .organisationId(noCountryOrg.getId())
                .name("Local RFC")
                .category("MENS")
                .ageGroup("SENIOR")
                .build();

        TeamResponse response = teamService.createTeam(request, null);

        assertThat(response.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.CLUB);
        assertThat(response.getCountryCode()).isEqualTo("MY");
    }

    @Test
    void createTeam_withExplicitTeamTypeAndCountryCode_persistsAndMapsThem() {
        when(organisationRepository.findById(org.getId())).thenReturn(Optional.of(org));
        when(teamRepository.existsBySlug(any())).thenReturn(false);
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> {
            Team t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });
        when(playerTeamService.getTeamRoster(any(), any())).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamCreateRequest request = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                .organisationId(org.getId())
                .name("Japan National XV")
                .category("MENS")
                .ageGroup("SENIOR")
                .teamType(com.athleticaos.backend.enums.TeamType.NATIONAL)
                .countryCode("JP")
                .build();

        TeamResponse response = teamService.createTeam(request, null);

        assertThat(response.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.NATIONAL);
        assertThat(response.getCountryCode()).isEqualTo("JP");
    }

    @Test
    void createTeam_withInvalidCountryCode_throwsIllegalArgumentAndNeverSaves() {
        when(organisationRepository.findById(org.getId())).thenReturn(Optional.of(org));
        when(teamRepository.existsBySlug(any())).thenReturn(false);

        for (String badCode : List.of("sg", "MYS", "12", "")) {
            com.athleticaos.backend.dtos.team.TeamCreateRequest request = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                    .organisationId(org.getId())
                    .name("Bad Country Team")
                    .category("MENS")
                    .ageGroup("SENIOR")
                    .countryCode(badCode)
                    .build();

            assertThatThrownBy(() -> teamService.createTeam(request, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Country code");
        }
        verify(teamRepository, never()).save(any());
    }

    @Test
    void updateTeam_updatesTeamTypeAndCountryCode_andRejectsInvalidCountryCode() {
        team.setTeamType(com.athleticaos.backend.enums.TeamType.CLUB);
        team.setCountryCode("MY");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamUpdateRequest validReq = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .teamType(com.athleticaos.backend.enums.TeamType.INVITATIONAL)
                .countryCode("HK")
                .build();

        TeamResponse updated = teamService.updateTeam(teamId, validReq, null);
        assertThat(updated.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.INVITATIONAL);
        assertThat(updated.getCountryCode()).isEqualTo("HK");

        com.athleticaos.backend.dtos.team.TeamUpdateRequest invalidReq = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .countryCode("hk")
                .build();

        assertThatThrownBy(() -> teamService.updateTeam(teamId, invalidReq, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Country code");
    }

    @Test
    void updateTeam_whenStateIsBlank_clearsStateToNull() {
        team.setState("Selangor");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamUpdateRequest req = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .state("")
                .build();

        TeamResponse updated = teamService.updateTeam(teamId, req, null);

        assertThat(team.getState()).isNull();
        assertThat(updated.getState()).isNull();
    }

    @Test
    void updateTeam_whenStateIsSpaces_clearsStateToNull() {
        team.setState("Selangor");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamUpdateRequest req = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .state("   ")
                .build();

        TeamResponse updated = teamService.updateTeam(teamId, req, null);

        assertThat(team.getState()).isNull();
        assertThat(updated.getState()).isNull();
    }

    @Test
    void updateTeam_whenStateIsMissing_keepsExistingState() {
        team.setState("Selangor");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamUpdateRequest req = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .name("Team Alpha Renamed")
                .build();

        TeamResponse updated = teamService.updateTeam(teamId, req, null);

        assertThat(team.getState()).isEqualTo("Selangor");
        assertThat(updated.getState()).isEqualTo("Selangor");
    }

    @Test
    void updateTeam_whenStateHasValue_trimsAndSavesState() {
        team.setState("Selangor");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamUpdateRequest paddedReq = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .state("  Johor  ")
                .build();

        TeamResponse updatedPadded = teamService.updateTeam(teamId, paddedReq, null);
        assertThat(team.getState()).isEqualTo("Johor");
        assertThat(updatedPadded.getState()).isEqualTo("Johor");

        com.athleticaos.backend.dtos.team.TeamUpdateRequest normalReq = com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                .state("Penang")
                .build();

        TeamResponse updatedNormal = teamService.updateTeam(teamId, normalReq, null);
        assertThat(team.getState()).isEqualTo("Penang");
        assertThat(updatedNormal.getState()).isEqualTo("Penang");
    }

    @Test
    void updateTeam_shortName_nullKeeps_emptyAndBlankRemove_valueTrimsAndSaves() {
        team.setShortName("KLT");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse kept = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().name("Team Alpha").build(),
                null);
        assertThat(team.getShortName()).isEqualTo("KLT");
        assertThat(kept.getShortName()).isEqualTo("KLT");

        TeamResponse clearedEmpty = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().shortName("").build(),
                null);
        assertThat(team.getShortName()).isNull();
        assertThat(clearedEmpty.getShortName()).isNull();

        team.setShortName("KLT");
        TeamResponse clearedBlank = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().shortName("   ").build(),
                null);
        assertThat(team.getShortName()).isNull();
        assertThat(clearedBlank.getShortName()).isNull();

        TeamResponse savedTrimmed = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().shortName("  SEL  ").build(),
                null);
        assertThat(team.getShortName()).isEqualTo("SEL");
        assertThat(savedTrimmed.getShortName()).isEqualTo("SEL");
    }

    @Test
    void updateTeam_logoUrl_nullKeeps_emptyAndBlankRemove_andFallsBackToOrgLogo() {
        org.setLogoUrl("/api/v1/uploads/org.png");
        team.setLogoUrl("/api/v1/uploads/team.png");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse kept = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().name("Team Alpha").build(),
                null);
        assertThat(team.getLogoUrl()).isEqualTo("/api/v1/uploads/team.png");
        assertThat(kept.getOwnLogoUrl()).isEqualTo("/api/v1/uploads/team.png");
        assertThat(kept.getLogoUrl()).isEqualTo("/api/v1/uploads/team.png");

        TeamResponse clearedEmpty = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().logoUrl("").build(),
                null);
        assertThat(team.getLogoUrl()).isNull();
        assertThat(clearedEmpty.getOwnLogoUrl()).isNull();
        assertThat(clearedEmpty.getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");

        team.setLogoUrl("/api/v1/uploads/team.png");
        TeamResponse clearedBlank = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder().logoUrl("   ").build(),
                null);
        assertThat(team.getLogoUrl()).isNull();
        assertThat(clearedBlank.getOwnLogoUrl()).isNull();
        assertThat(clearedBlank.getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");

        TeamResponse savedNew = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                        .logoUrl("http://staging-api.athleticaos.com:8080/uploads/new.png")
                        .build(),
                null);
        assertThat(team.getLogoUrl()).isEqualTo("http://staging-api.athleticaos.com:8080/uploads/new.png");
        assertThat(savedNew.getOwnLogoUrl()).isEqualTo("https://staging-api.athleticaos.com/uploads/new.png");
        assertThat(savedNew.getLogoUrl()).isEqualTo("https://staging-api.athleticaos.com/uploads/new.png");
    }

    @Test
    void updateTeam_savingTeamFollowingOrganisation_leavesOwnLogoNull() {
        org.setLogoUrl("/api/v1/uploads/org.png");
        team.setLogoUrl(null);
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> inv.getArgument(0));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse updated = teamService.updateTeam(
                teamId,
                com.athleticaos.backend.dtos.team.TeamUpdateRequest.builder()
                        .name("Team Alpha Updated")
                        .logoUrl("")
                        .shortName("")
                        .build(),
                null);

        assertThat(team.getLogoUrl()).isNull();
        assertThat(updated.getOwnLogoUrl()).isNull();
        assertThat(updated.getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");
    }

    @Test
    void getTeamByIdInScope_whenStoredLogoIsBlank_fallsBackToOrgLogoAndOwnLogoUrlIsNull() {
        org.setLogoUrl("/api/v1/uploads/org.png");
        team.setLogoUrl("   ");
        when(teamRepository.findById(teamId)).thenReturn(Optional.of(team));
        when(playerTeamService.getTeamRoster(teamId, null)).thenReturn(Collections.emptyList());

        TeamResponse response = teamService.getTeamByIdInScope(teamId);

        assertThat(response.getOwnLogoUrl()).isNull();
        assertThat(response.getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");
    }

    @Test
    void createTeam_andBulkCreate_withBlankShortNameAndLogoUrl_storesNull() {
        org.setLogoUrl("/api/v1/uploads/org.png");
        when(organisationRepository.findById(org.getId())).thenReturn(Optional.of(org));
        when(teamRepository.existsBySlug(any())).thenReturn(false);
        java.util.List<Team> savedEntities = new java.util.ArrayList<>();
        when(teamRepository.save(any(Team.class))).thenAnswer(inv -> {
            Team t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            savedEntities.add(t);
            return t;
        });
        when(playerTeamService.getTeamRoster(any(), any())).thenReturn(Collections.emptyList());

        com.athleticaos.backend.dtos.team.TeamCreateRequest singleReq = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                .organisationId(org.getId())
                .name("Blank Fields RFC")
                .shortName("   ")
                .logoUrl("")
                .category("MENS")
                .ageGroup("SENIOR")
                .build();

        TeamResponse singleRes = teamService.createTeam(singleReq, null);
        assertThat(savedEntities.get(0).getShortName()).isNull();
        assertThat(savedEntities.get(0).getLogoUrl()).isNull();
        assertThat(singleRes.getShortName()).isNull();
        assertThat(singleRes.getOwnLogoUrl()).isNull();
        assertThat(singleRes.getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");

        com.athleticaos.backend.dtos.team.TeamCreateRequest bulkReq = com.athleticaos.backend.dtos.team.TeamCreateRequest.builder()
                .organisationId(org.getId())
                .name("Bulk Blank RFC")
                .shortName("")
                .logoUrl("   ")
                .category("MENS")
                .ageGroup("SENIOR")
                .build();

        List<TeamResponse> bulkRes = teamService.createBulkTeams(List.of(bulkReq), null);
        assertThat(bulkRes).hasSize(1);
        assertThat(savedEntities.get(1).getShortName()).isNull();
        assertThat(savedEntities.get(1).getLogoUrl()).isNull();
        assertThat(bulkRes.get(0).getOwnLogoUrl()).isNull();
        assertThat(bulkRes.get(0).getLogoUrl()).isEqualTo("/api/v1/uploads/org.png");
    }
}
