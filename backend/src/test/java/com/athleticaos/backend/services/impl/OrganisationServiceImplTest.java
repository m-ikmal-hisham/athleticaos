package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.org.OrganisationUpdateRequest;
import com.athleticaos.backend.dtos.person.RegisterPersonRequest;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.exceptions.DuplicateEmailException;
import com.athleticaos.backend.exceptions.EmailRequiredException;
import com.athleticaos.backend.repositories.OrganisationPersonRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.PersonRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.PersonDuplicateService;
import com.athleticaos.backend.services.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import com.athleticaos.backend.entities.OrganisationPerson;
import com.athleticaos.backend.entities.Person;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import jakarta.persistence.EntityNotFoundException;

@ExtendWith(MockitoExtension.class)
@SuppressWarnings("null")
class OrganisationServiceImplTest {

    @Mock
    private OrganisationRepository organisationRepository;
    @Mock
    private TeamRepository teamRepository;
    @Mock
    private PersonRepository personRepository;
    @Mock
    private OrganisationPersonRepository organisationPersonRepository;
    @Mock
    private UserService userService;
    @Mock
    private PersonDuplicateService personDuplicateService;
    @Mock
    private AuditLogger auditLogger;
    @Mock
    private ObjectProvider<HttpServletRequest> requestProvider;
    @Mock
    private AccessScopeService accessScopeService;

    @InjectMocks
    private OrganisationServiceImpl organisationService;

    private UUID organisationId;
    private Organisation organisation;

    @BeforeEach
    void setUp() {
        organisationId = UUID.randomUUID();
        organisation = Organisation.builder()
                .id(organisationId)
                .name("Test Organisation")
                .build();
        lenient().when(accessScopeService.isOrganisationInScope(any())).thenReturn(true);
    }

    @Test
    void registerPerson_missingEmail_throwsEmailRequiredException() {
        RegisterPersonRequest request = new RegisterPersonRequest();
        request.setFirstName("Test");
        request.setLastName("User");
        request.setGender("MALE");
        request.setDob(LocalDate.of(2000, 1, 1));
        request.setEmail("   ");

        when(organisationRepository.findById(organisationId)).thenReturn(Optional.of(organisation));

        assertThatThrownBy(() -> organisationService.registerPerson(organisationId, request))
                .isInstanceOf(EmailRequiredException.class);
    }

    @Test
    void registerPerson_duplicateEmailDifferentCase_throwsDuplicateEmailException() {
        RegisterPersonRequest request = new RegisterPersonRequest();
        request.setFirstName("Test");
        request.setLastName("User");
        request.setGender("MALE");
        request.setDob(LocalDate.of(2000, 1, 1));
        request.setEmail("Case@Example.Test");

        when(organisationRepository.findById(organisationId)).thenReturn(Optional.of(organisation));
        when(personRepository.existsByEmailIgnoreCase("case@example.test")).thenReturn(true);

        assertThatThrownBy(() -> organisationService.registerPerson(organisationId, request))
                .isInstanceOf(DuplicateEmailException.class);
        verify(personRepository).existsByEmailIgnoreCase("case@example.test");
    }

    @Test
    void getPersonsByOrganisationInScope_whenInScope_returnsPersons() {
        when(accessScopeService.isOrganisationInScope(organisationId)).thenReturn(true);
        Person person = new Person();
        person.setId(UUID.randomUUID());
        person.setFirstName("Person");
        person.setLastName("A");
        person.setEmail("person.a@example.test");
        person.setRegistrationNo("AOS-900001");
        OrganisationPerson op = OrganisationPerson.builder().organisation(organisation).person(person).build();
        when(organisationPersonRepository.findByOrganisationIdOrHierarchy(organisationId)).thenReturn(List.of(op));

        var result = organisationService.getPersonsByOrganisationInScope(organisationId);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).getRegistrationNo()).isEqualTo("AOS-900001");
        assertThat(result.get(0).getEmail()).isEqualTo("person.a@example.test");
    }

    @Test
    void getPersonsByOrganisationInScope_whenOutOfScope_returnsEmptyList() {
        when(accessScopeService.isOrganisationInScope(organisationId)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        var result = organisationService.getPersonsByOrganisationInScope(organisationId);

        assertThat(result).isEmpty();
        verify(organisationPersonRepository, org.mockito.Mockito.never()).findByOrganisationIdOrHierarchy(any());
    }

    @Test
    void getPersonsByOrganisationInScope_whenSuperAdmin_returnsPersons() {
        when(accessScopeService.isOrganisationInScope(organisationId)).thenReturn(true);
        when(organisationPersonRepository.findByOrganisationIdOrHierarchy(organisationId)).thenReturn(List.of());

        var result = organisationService.getPersonsByOrganisationInScope(organisationId);

        assertThat(result).isNotNull();
    }

    // W3: registerPerson scope test
    @Test
    void registerPerson_whenOrganisationOutOfScope_throwsNotFoundWithExactMessageAndNeverChecksDuplicates() {
        when(organisationRepository.findById(organisationId)).thenReturn(Optional.of(organisation));
        when(accessScopeService.isOrganisationInScope(organisationId)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        RegisterPersonRequest request = new RegisterPersonRequest();
        request.setFirstName("Person");
        request.setLastName("Synthetic A");
        request.setGender("MALE");
        request.setDob(LocalDate.of(1993, 3, 3));
        request.setEmail("person.synthetic.a@example.test");

        assertThatThrownBy(() -> organisationService.registerPerson(organisationId, request))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage("Organisation not found with ID: " + organisationId);

        verify(personDuplicateService, never()).check(any(), any(), any(), any(), any());
        verify(personRepository, never()).saveAndFlush(any());
    }

    @Test
    void getOrganisationOptions_whenSuperAdmin_seesAll() {
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
        Organisation org1 = Organisation.builder().id(UUID.randomUUID()).name("Beta Club").orgType("CLUB").build();
        Organisation org2 = Organisation.builder().id(UUID.randomUUID()).name("Alpha Club").orgType("CLUB").build();
        when(organisationRepository.findAllWithParentOrg()).thenReturn(List.of(org1, org2));

        var options = organisationService.getOrganisationOptions();

        assertThat(options).hasSize(2);
        // Verify sorted by name
        assertThat(options.get(0).getName()).isEqualTo("Alpha Club");
        assertThat(options.get(1).getName()).isEqualTo("Beta Club");
        verify(organisationRepository).findAllWithParentOrg();
    }

    @Test
    void getOrganisationOptions_whenOrgAdmin_seesOnlyOwnHierarchy() {
        UUID accessibleOrgId = UUID.randomUUID();
        when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(java.util.Set.of(accessibleOrgId));
        Organisation org = Organisation.builder().id(accessibleOrgId).name("My Org").orgType("STATE").build();
        when(organisationRepository.findAllByIdInWithParentOrg(java.util.Set.of(accessibleOrgId)))
                .thenReturn(List.of(org));

        var options = organisationService.getOrganisationOptions();

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getId()).isEqualTo(accessibleOrgId);
        assertThat(options.get(0).getName()).isEqualTo("My Org");
        verify(organisationRepository).findAllByIdInWithParentOrg(java.util.Set.of(accessibleOrgId));
    }

    @Test
    void updateOrganisation_whenSlugIsMissing_generatesUniqueSlugFromUpdatedName() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Old Org")
                .slug(null)
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.findBySlug("updated-org")).thenReturn(Optional.empty());
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder()
                .name("Updated Org")
                .build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getName()).isEqualTo("Updated Org");
        assertThat(response.getSlug()).isEqualTo("updated-org");
        verify(organisationRepository).findBySlug("updated-org");
    }

    @Test
    void updateOrganisation_whenSlugIsBlank_generatesUniqueSlug() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Old Org")
                .slug("   ")
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.findBySlug("old-org")).thenReturn(Optional.empty());
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder().build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getSlug()).isEqualTo("old-org");
        verify(organisationRepository).findBySlug("old-org");
    }

    @Test
    void updateOrganisation_whenSlugAlreadyExists_retainsExistingSlugEvenOnRename() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Old Name")
                .slug("original-slug")
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder()
                .name("Brand New Name")
                .build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getName()).isEqualTo("Brand New Name");
        assertThat(response.getSlug()).isEqualTo("original-slug");
        verify(organisationRepository, never()).findBySlug(any());
    }

    @Test
    void generateUniqueSlug_whenNameIsSymbolsOnly_fallsBackToOrgAndIdPrefix() {
        UUID orgId = UUID.fromString("12345678-1111-2222-3333-444455556666");

        // 1. With ID and available slug
        when(organisationRepository.findBySlug("org-12345678")).thenReturn(Optional.empty());
        String slug1 = organisationService.generateUniqueSlug("!@#$%", orgId);
        assertThat(slug1).isEqualTo("org-12345678");

        // 2. With ID and clashing slug
        when(organisationRepository.findBySlug("org-12345678")).thenReturn(Optional.of(new Organisation()));
        when(organisationRepository.findBySlug("org-12345678-1")).thenReturn(Optional.empty());
        String slug2 = organisationService.generateUniqueSlug("!@#$%", orgId);
        assertThat(slug2).isEqualTo("org-12345678-1");

        // 3. Without ID and available slug
        when(organisationRepository.findBySlug("org")).thenReturn(Optional.empty());
        String slug3 = organisationService.generateUniqueSlug("---", null);
        assertThat(slug3).isEqualTo("org");

        // 4. Without ID and clashing slug
        when(organisationRepository.findBySlug("org")).thenReturn(Optional.of(new Organisation()));
        when(organisationRepository.findBySlug("org-1")).thenReturn(Optional.empty());
        String slug4 = organisationService.generateUniqueSlug("---", null);
        assertThat(slug4).isEqualTo("org-1");
    }

    @Test
    void updateOrganisation_whenCountryCodeChanges_cascadesToMatchingAndNullTeamsOnly() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Singapore Rugby")
                .slug("singapore-rugby")
                .countryCode("MY")
                .build();

        com.athleticaos.backend.entities.Team matchingTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team Matching")
                .organisation(org)
                .countryCode("MY")
                .teamType(com.athleticaos.backend.enums.TeamType.CLUB)
                .build();
        com.athleticaos.backend.entities.Team nullCountryTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team Null")
                .organisation(org)
                .countryCode(null)
                .teamType(com.athleticaos.backend.enums.TeamType.SCHOOL)
                .build();
        com.athleticaos.backend.entities.Team customCountryTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team Custom")
                .organisation(org)
                .countryCode("JP")
                .teamType(com.athleticaos.backend.enums.TeamType.INVITATIONAL)
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(teamRepository.findByOrganisationId(orgId))
                .thenReturn(List.of(matchingTeam, nullCountryTeam, customCountryTeam));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder()
                .countryCode("SG")
                .build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getCountryCode()).isEqualTo("SG");
        assertThat(matchingTeam.getCountryCode()).isEqualTo("SG");
        assertThat(nullCountryTeam.getCountryCode()).isEqualTo("SG");
        assertThat(customCountryTeam.getCountryCode()).isEqualTo("JP");
        // Team types are never changed automatically
        assertThat(matchingTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.CLUB);
        assertThat(nullCountryTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.SCHOOL);
        assertThat(customCountryTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.INVITATIONAL);

        verify(teamRepository).saveAll(List.of(matchingTeam, nullCountryTeam));
    }

    @Test
    void updateOrganisation_whenCountryCodeClearedForContinentalOrg_doesNotChangeTeams() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Asia Rugby")
                .slug("asia-rugby")
                .countryCode("MY")
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder()
                .countryCode("")
                .build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getCountryCode()).isNull();
        verify(teamRepository, never()).findByOrganisationId(any());
        verify(teamRepository, never()).saveAll(any());
    }

    @Test
    void updateOrganisation_whenOldCountryCodeIsNull_movesMYTeamsAndLeavesManualCountryAlone() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder()
                .id(orgId)
                .name("Selangor Rugby")
                .slug("selangor")
                .countryCode(null)
                .build();

        com.athleticaos.backend.entities.Team myDefaultTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team MY")
                .organisation(org)
                .countryCode("MY")
                .teamType(com.athleticaos.backend.enums.TeamType.CLUB)
                .build();
        com.athleticaos.backend.entities.Team nullCountryTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team Null")
                .organisation(org)
                .countryCode(null)
                .teamType(com.athleticaos.backend.enums.TeamType.SCHOOL)
                .build();
        com.athleticaos.backend.entities.Team manualThTeam = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team TH")
                .organisation(org)
                .countryCode("TH")
                .teamType(com.athleticaos.backend.enums.TeamType.INVITATIONAL)
                .build();

        when(organisationRepository.findById(orgId)).thenReturn(Optional.of(org));
        when(organisationRepository.save(any(Organisation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(teamRepository.findByOrganisationId(orgId))
                .thenReturn(List.of(myDefaultTeam, nullCountryTeam, manualThTeam));

        OrganisationUpdateRequest request = OrganisationUpdateRequest.builder()
                .countryCode("SG")
                .build();

        var response = organisationService.updateOrganisation(orgId, request);

        assertThat(response.getCountryCode()).isEqualTo("SG");
        assertThat(myDefaultTeam.getCountryCode()).isEqualTo("SG");
        assertThat(nullCountryTeam.getCountryCode()).isEqualTo("SG");
        assertThat(manualThTeam.getCountryCode()).isEqualTo("TH");
        assertThat(myDefaultTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.CLUB);
        assertThat(nullCountryTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.SCHOOL);
        assertThat(manualThTeam.getTeamType()).isEqualTo(com.athleticaos.backend.enums.TeamType.INVITATIONAL);

        verify(teamRepository).saveAll(List.of(myDefaultTeam, nullCountryTeam));
    }
}
