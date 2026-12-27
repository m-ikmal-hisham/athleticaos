package com.athleticaos.backend.services;

import com.athleticaos.backend.dtos.tournament.TournamentResponse;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Season;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.TournamentStatus;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.OrganisationRepository;
import com.athleticaos.backend.repositories.SeasonRepository;
import com.athleticaos.backend.repositories.TournamentRepository;
import com.athleticaos.backend.repositories.TournamentPlayerRepository;
import com.athleticaos.backend.repositories.TournamentTeamRepository;
import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.services.impl.TournamentServiceImpl;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentStageRepository;
import com.athleticaos.backend.entities.TournamentStage;
import com.athleticaos.backend.entities.TournamentTeam;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.TournamentCategory;
import com.athleticaos.backend.enums.TournamentStageType;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import jakarta.persistence.EntityNotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TournamentServiceTest {

    @Mock
    private TournamentRepository tournamentRepository;
    @Mock
    private OrganisationRepository organisationRepository;
    @Mock
    private SeasonRepository seasonRepository;
    @Mock
    private UserService userService;
    @Mock
    private MatchRepository matchRepository;
    @Mock
    private TournamentTeamRepository tournamentTeamRepository;
    @Mock
    private TournamentStageRepository tournamentStageRepository;
    @Mock
    private AuditLogger auditLogger;
    @Mock
    private FormatService formatService;
    @Mock
    private TeamRepository teamRepository;
    @Mock
    private TournamentPlayerRepository tournamentPlayerRepository;
    @Mock
    private com.athleticaos.backend.repositories.TournamentVenueRepository venueRepository;
    @Mock
    private com.athleticaos.backend.services.AccessScopeService accessScopeService;

    @InjectMocks
    private TournamentServiceImpl tournamentService;

    @Test
    void getAllTournaments_ShouldReturnTournaments_WhenUserHasAccess() {
        // Arrange
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder().id(orgId).name("Test Org").build();

        Tournament tournament = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Test Tournament")
                .organiserOrg(org)
                .level("National")
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(2))
                .status(TournamentStatus.DRAFT)
                .categories(Collections.emptyList())
                .deleted(false)
                .build();

        Set<UUID> accessibleTournamentIds = Set.of(tournament.getId());

        when(accessScopeService.getAccessibleTournamentIds()).thenReturn(accessibleTournamentIds);
        when(tournamentRepository.findByIdIn(accessibleTournamentIds)).thenReturn(List.of(tournament));

        // Act
        List<TournamentResponse> result = tournamentService.getAllTournaments(null);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.size());
        assertEquals("Test Tournament", result.get(0).getName());
        verify(tournamentRepository).findByIdIn(accessibleTournamentIds);
    }

    @Test
    void getAllTournaments_ShouldReturnEmpty_WhenUserHasNoAccess() {
        // Arrange
        when(accessScopeService.getAccessibleTournamentIds()).thenReturn(Collections.emptySet());

        // Act
        List<TournamentResponse> result = tournamentService.getAllTournaments(null);

        // Assert
        assertNotNull(result);
        assertTrue(result.isEmpty());
        // Verify repository was NOT called
        verify(tournamentRepository, never()).findByIdIn(any());
        verify(tournamentRepository, never()).findAll();
    }

    @Test
    void updateTournament_moveOrganiser_outOfScope_throwsEntityNotFoundException_andOrganiserUnchanged() {
        UUID orgAId = UUID.randomUUID();
        UUID orgBId = UUID.randomUUID();
        Organisation orgA = Organisation.builder().id(orgAId).name("Org A").build();
        Tournament tournament = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Tournament A")
                .organiserOrg(orgA)
                .deleted(false)
                .build();

        when(tournamentRepository.findById(tournament.getId())).thenReturn(java.util.Optional.of(tournament));
        when(accessScopeService.isOrganisationInScope(orgBId)).thenReturn(false);
        when(accessScopeService.getCurrentUserId()).thenReturn(UUID.randomUUID());

        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest request = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        request.setOrganiserOrgId(orgBId);

        assertThrows(jakarta.persistence.EntityNotFoundException.class, () ->
                tournamentService.updateTournament(tournament.getId(), request, null)
        );

        assertEquals(orgA, tournament.getOrganiserOrg());
        verify(organisationRepository, never()).findById(orgBId);
    }

    @Test
    void updateTournament_moveOrganiser_childOrgInScope_allowed() {
        UUID orgAId = UUID.randomUUID();
        UUID childOrgId = UUID.randomUUID();
        Organisation orgA = Organisation.builder().id(orgAId).name("Org A").build();
        Organisation childOrg = Organisation.builder().id(childOrgId).name("Child Org").build();
        Tournament tournament = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Tournament A")
                .organiserOrg(orgA)
                .deleted(false)
                .categories(Collections.emptyList())
                .build();

        when(tournamentRepository.findById(tournament.getId())).thenReturn(java.util.Optional.of(tournament));
        when(accessScopeService.isOrganisationInScope(childOrgId)).thenReturn(true);
        when(organisationRepository.findById(childOrgId)).thenReturn(java.util.Optional.of(childOrg));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest request = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        request.setOrganiserOrgId(childOrgId);

        TournamentResponse response = tournamentService.updateTournament(tournament.getId(), request, null);
        assertNotNull(response);
        assertEquals(childOrgId, tournament.getOrganiserOrg().getId());
    }

    @Test
    void updateTournament_moveOrganiser_superAdmin_allowed() {
        UUID orgAId = UUID.randomUUID();
        UUID anyOrgId = UUID.randomUUID();
        Organisation orgA = Organisation.builder().id(orgAId).name("Org A").build();
        Organisation anyOrg = Organisation.builder().id(anyOrgId).name("Any Org").build();
        Tournament tournament = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Tournament A")
                .organiserOrg(orgA)
                .deleted(false)
                .categories(Collections.emptyList())
                .build();

        when(tournamentRepository.findById(tournament.getId())).thenReturn(java.util.Optional.of(tournament));
        when(accessScopeService.isOrganisationInScope(anyOrgId)).thenReturn(true);
        when(organisationRepository.findById(anyOrgId)).thenReturn(java.util.Optional.of(anyOrg));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest request = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        request.setOrganiserOrgId(anyOrgId);

        TournamentResponse response = tournamentService.updateTournament(tournament.getId(), request, null);
        assertNotNull(response);
        assertEquals(anyOrgId, tournament.getOrganiserOrg().getId());
    }

    @Test
    void updateTournament_sameOrganiserReSent_allowedWithoutScopeCheck() {
        UUID orgAId = UUID.randomUUID();
        Organisation orgA = Organisation.builder().id(orgAId).name("Org A").build();
        Tournament tournament = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Tournament A")
                .organiserOrg(orgA)
                .deleted(false)
                .categories(Collections.emptyList())
                .build();

        when(tournamentRepository.findById(tournament.getId())).thenReturn(java.util.Optional.of(tournament));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest request = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        request.setOrganiserOrgId(orgAId);

        TournamentResponse response = tournamentService.updateTournament(tournament.getId(), request, null);
        assertNotNull(response);
        assertEquals(orgAId, tournament.getOrganiserOrg().getId());
        verify(accessScopeService, never()).isOrganisationInScope(any());
        verify(organisationRepository, never()).findById(any());
    }

    @Test
    void updateFeatured_superAdmin_featuresAndReorders_shiftsAndClosesGaps() {
        Tournament t1 = Tournament.builder().id(UUID.randomUUID()).name("T1").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        Tournament t2 = Tournament.builder().id(UUID.randomUUID()).name("T2").isPublished(true).featured(true).featuredOrder(2).categories(Collections.emptyList()).build();
        Tournament newT = Tournament.builder().id(UUID.randomUUID()).name("New T").isPublished(true).featured(false).categories(Collections.emptyList()).build();

        when(tournamentRepository.findById(newT.getId())).thenReturn(java.util.Optional.of(newT));
        when(accessScopeService.isSuperAdmin()).thenReturn(true);
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t1, t2)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, 1);

        TournamentResponse response = tournamentService.updateFeatured(newT.getId(), req, null);

        assertTrue(response.isFeatured());
        assertEquals(1, response.getFeaturedOrder());
        assertEquals(2, t1.getFeaturedOrder());
        assertEquals(3, t2.getFeaturedOrder());
        verify(auditLogger).logTournamentFeatured(eq(newT.getId()), eq(1), isNull());
    }

    @Test
    void updateFeatured_orgAdmin_ignoresFeaturedOrder_appendsLast() {
        Tournament t1 = Tournament.builder().id(UUID.randomUUID()).name("T1").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        Tournament newT = Tournament.builder().id(UUID.randomUUID()).name("New T").isPublished(true).featured(false).categories(Collections.emptyList()).build();

        when(tournamentRepository.findById(newT.getId())).thenReturn(java.util.Optional.of(newT));
        when(accessScopeService.isSuperAdmin()).thenReturn(false);
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t1)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, 1);

        TournamentResponse response = tournamentService.updateFeatured(newT.getId(), req, null);

        assertTrue(response.isFeatured());
        assertEquals(2, response.getFeaturedOrder());
        assertEquals(1, t1.getFeaturedOrder());
    }

    @Test
    void updateFeatured_orgAdmin_whenFull_throws400() {
        Tournament newT = Tournament.builder().id(UUID.randomUUID()).name("New T").isPublished(true).featured(false).build();
        when(tournamentRepository.findById(newT.getId())).thenReturn(java.util.Optional.of(newT));
        when(accessScopeService.isSuperAdmin()).thenReturn(false);
        List<Tournament> fullList = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            fullList.add(Tournament.builder().id(UUID.randomUUID()).name("T" + i).isPublished(true).featured(true).featuredOrder(i + 1).build());
        }
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(fullList);

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> tournamentService.updateFeatured(newT.getId(), req, null));
        assertEquals("The home page already shows six tournaments. Ask a platform administrator to make room.", ex.getMessage());
    }

    @Test
    void updateFeatured_superAdmin_whenFull_throws400() {
        Tournament newT = Tournament.builder().id(UUID.randomUUID()).name("New T").isPublished(true).featured(false).build();
        when(tournamentRepository.findById(newT.getId())).thenReturn(java.util.Optional.of(newT));
        when(accessScopeService.isSuperAdmin()).thenReturn(true);
        List<Tournament> fullList = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            fullList.add(Tournament.builder().id(UUID.randomUUID()).name("T" + i).isPublished(true).featured(true).featuredOrder(i + 1).build());
        }
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(fullList);

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, 1);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> tournamentService.updateFeatured(newT.getId(), req, null));
        assertEquals("Six tournaments are already featured. Remove one first.", ex.getMessage());
    }

    @Test
    void updateFeatured_invalidOrder_throws400() {
        Tournament t = Tournament.builder().id(UUID.randomUUID()).name("T").isPublished(true).build();
        when(tournamentRepository.findById(t.getId())).thenReturn(java.util.Optional.of(t));

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, 7);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> tournamentService.updateFeatured(t.getId(), req, null));
        assertEquals("Order must be between 1 and 6.", ex.getMessage());
    }

    @Test
    void updateFeatured_unpublishedOrDeleted_throws400() {
        Tournament unpublished = Tournament.builder().id(UUID.randomUUID()).name("Unpublished").isPublished(false).build();
        when(tournamentRepository.findById(unpublished.getId())).thenReturn(java.util.Optional.of(unpublished));

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(true, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> tournamentService.updateFeatured(unpublished.getId(), req, null));
        assertEquals("Only published tournaments can be featured.", ex.getMessage());
    }

    @Test
    void updateFeatured_unfeaturesAndClosesGaps() {
        Tournament t1 = Tournament.builder().id(UUID.randomUUID()).name("T1").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        Tournament t2 = Tournament.builder().id(UUID.randomUUID()).name("T2").isPublished(true).featured(true).featuredOrder(2).categories(Collections.emptyList()).build();
        Tournament t3 = Tournament.builder().id(UUID.randomUUID()).name("T3").isPublished(true).featured(true).featuredOrder(3).categories(Collections.emptyList()).build();

        when(tournamentRepository.findById(t2.getId())).thenReturn(java.util.Optional.of(t2));
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t1, t2, t3)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest req =
                new com.athleticaos.backend.dtos.tournament.TournamentFeaturedRequest(false, null);

        TournamentResponse response = tournamentService.updateFeatured(t2.getId(), req, null);

        assertFalse(response.isFeatured());
        assertNull(response.getFeaturedOrder());
        assertEquals(1, t1.getFeaturedOrder());
        assertEquals(2, t3.getFeaturedOrder());
        verify(auditLogger).logTournamentUnfeatured(eq(t2.getId()), isNull());
    }

    @Test
    void updatePublishStatus_whenFalse_unfeatures() {
        Tournament t = Tournament.builder().id(UUID.randomUUID()).name("T").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        when(tournamentRepository.findById(t.getId())).thenReturn(java.util.Optional.of(t));
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        TournamentResponse response = tournamentService.updatePublishStatus(t.getId(), false, null);

        assertFalse(response.isPublished());
        assertFalse(t.isFeatured());
        assertNull(t.getFeaturedOrder());
        verify(auditLogger).logTournamentUnfeatured(eq(t.getId()), isNull());
    }

    @Test
    void updateStatus_whenDraft_unfeatures() {
        Tournament t = Tournament.builder().id(UUID.randomUUID()).name("T").isPublished(true).status(TournamentStatus.PUBLISHED).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        when(tournamentRepository.findById(t.getId())).thenReturn(java.util.Optional.of(t));
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        TournamentResponse response = tournamentService.updateStatus(t.getId(), TournamentStatus.DRAFT, null);

        assertEquals("Draft", response.getStatus());
        assertFalse(t.isFeatured());
        assertNull(t.getFeaturedOrder());
        verify(auditLogger).logTournamentUnfeatured(eq(t.getId()), isNull());
    }

    @Test
    void updateTournament_whenUnpublished_unfeatures() {
        Tournament t = Tournament.builder().id(UUID.randomUUID()).name("T").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        when(tournamentRepository.findById(t.getId())).thenReturn(java.util.Optional.of(t));
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest req = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        req.setIsPublished(false);

        TournamentResponse response = tournamentService.updateTournament(t.getId(), req, null);

        assertFalse(response.isPublished());
        assertFalse(t.isFeatured());
        assertNull(t.getFeaturedOrder());
        verify(auditLogger).logTournamentUnfeatured(eq(t.getId()), isNull());
    }

    @Test
    void deleteTournament_unfeatures() {
        Tournament t = Tournament.builder().id(UUID.randomUUID()).name("T").isPublished(true).featured(true).featuredOrder(1).categories(Collections.emptyList()).build();
        when(tournamentRepository.findById(t.getId())).thenReturn(java.util.Optional.of(t));
        when(tournamentRepository.findFeaturedForUpdate()).thenReturn(new java.util.ArrayList<>(List.of(t)));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));

        tournamentService.deleteTournament(t.getId());

        assertTrue(t.getDeleted());
        assertFalse(t.isFeatured());
        assertNull(t.getFeaturedOrder());
        verify(auditLogger).logTournamentUnfeatured(eq(t.getId()), isNull());
    }

    @Test
    void getFeaturedTournaments_returnsMax6Ordered() {
        Tournament t1 = Tournament.builder().id(UUID.randomUUID()).name("T1").isPublished(true)
                .status(com.athleticaos.backend.enums.TournamentStatus.PUBLISHED).featured(true).featuredOrder(1)
                .categories(Collections.emptyList()).build();
        Tournament t2 = Tournament.builder().id(UUID.randomUUID()).name("T2").isPublished(true)
                .status(com.athleticaos.backend.enums.TournamentStatus.LIVE).featured(true).featuredOrder(2)
                .categories(Collections.emptyList()).build();
        Tournament tDraft = Tournament.builder().id(UUID.randomUUID()).name("TDraft").isPublished(true)
                .status(com.athleticaos.backend.enums.TournamentStatus.DRAFT).featured(true).featuredOrder(3)
                .categories(Collections.emptyList()).build();

        when(tournamentRepository.findFeaturedPublished()).thenReturn(List.of(t1, t2, tDraft));

        List<TournamentResponse> results = tournamentService.getFeaturedTournaments();

        assertEquals(2, results.size());
        assertEquals("T1", results.get(0).getName());
        assertEquals("T2", results.get(1).getName());
    }

    @Test
    void deleteEmptyStage_removesEmptyKnockoutStage_andClosesDisplayOrderGap() {
        UUID tournamentId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Tournament t = Tournament.builder().id(tournamentId).build();
        TournamentStage stageToRemove = TournamentStage.builder()
                .id(stageId).tournament(t).name("Plate Final").displayOrder(2).stageType(TournamentStageType.FINAL).build();
        TournamentStage stageBefore = TournamentStage.builder()
                .id(UUID.randomUUID()).tournament(t).name("Cup Final").displayOrder(1).build();
        TournamentStage stageAfter = TournamentStage.builder()
                .id(UUID.randomUUID()).tournament(t).name("Bowl Final").displayOrder(3).build();

        when(tournamentStageRepository.findById(stageId)).thenReturn(Optional.of(stageToRemove));
        when(matchRepository.countByStageIdIncludingDeleted(stageId)).thenReturn(0L);
        when(tournamentStageRepository.findByTournamentIdOrderByDisplayOrderAsc(tournamentId))
                .thenReturn(new java.util.ArrayList<>(List.of(stageBefore, stageAfter)));

        tournamentService.deleteEmptyStage(tournamentId, stageId);

        verify(tournamentStageRepository).delete(stageToRemove);
        assertEquals(1, stageBefore.getDisplayOrder());
        assertEquals(2, stageAfter.getDisplayOrder()); // 3 decremented to 2
        verify(tournamentStageRepository).saveAll(any());
    }

    @Test
    void deleteEmptyStage_throws409WhenLiveMatchExists() {
        UUID tournamentId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Tournament t = Tournament.builder().id(tournamentId).build();
        TournamentStage stage = TournamentStage.builder().id(stageId).tournament(t).name("Plate Final").build();

        when(tournamentStageRepository.findById(stageId)).thenReturn(Optional.of(stage));
        when(matchRepository.countByStageIdIncludingDeleted(stageId)).thenReturn(1L);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> tournamentService.deleteEmptyStage(tournamentId, stageId));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("This stage still has matches. Delete or move them first.", ex.getReason());
        verify(tournamentStageRepository, never()).delete(any());
    }

    @Test
    void deleteEmptyStage_throws409WhenSoftDeletedMatchExists() {
        UUID tournamentId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Tournament t = Tournament.builder().id(tournamentId).build();
        TournamentStage stage = TournamentStage.builder().id(stageId).tournament(t).name("Plate Final").build();

        when(tournamentStageRepository.findById(stageId)).thenReturn(Optional.of(stage));
        // Soft-deleted match row exists
        when(matchRepository.countByStageIdIncludingDeleted(stageId)).thenReturn(1L);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> tournamentService.deleteEmptyStage(tournamentId, stageId));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("This stage still has matches. Delete or move them first.", ex.getReason());
        verify(tournamentStageRepository, never()).delete(any());
    }

    @Test
    void deleteEmptyStage_throws409WhenPoolHasAssignedActiveTeams() {
        UUID tournamentId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        TournamentCategory cat = TournamentCategory.builder().id(UUID.randomUUID()).name("Men").build();
        Tournament t = Tournament.builder().id(tournamentId).build();
        TournamentStage poolStage = TournamentStage.builder()
                .id(stageId).tournament(t).name("Pool A").isGroupStage(true).stageType(TournamentStageType.POOL).category(cat).build();

        TournamentTeam tt = TournamentTeam.builder()
                .id(UUID.randomUUID()).tournament(t).category(cat).poolNumber("Pool A").isActive(true).deleted(false).build();

        when(tournamentStageRepository.findById(stageId)).thenReturn(Optional.of(poolStage));
        when(matchRepository.countByStageIdIncludingDeleted(stageId)).thenReturn(0L);
        when(tournamentTeamRepository.findByTournamentId(tournamentId)).thenReturn(List.of(tt));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> tournamentService.deleteEmptyStage(tournamentId, stageId));
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals("Teams are still assigned to this pool.", ex.getReason());
        verify(tournamentStageRepository, never()).delete(any());
    }

    @Test
    void deleteEmptyStage_throws404WhenStageBelongsToAnotherTournament() {
        UUID tournamentId = UUID.randomUUID();
        UUID otherTournamentId = UUID.randomUUID();
        UUID stageId = UUID.randomUUID();
        Tournament otherT = Tournament.builder().id(otherTournamentId).build();
        TournamentStage stage = TournamentStage.builder().id(stageId).tournament(otherT).name("Other Stage").build();

        when(tournamentStageRepository.findById(stageId)).thenReturn(Optional.of(stage));

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> tournamentService.deleteEmptyStage(tournamentId, stageId));
        assertTrue(ex.getMessage().contains("Stage not found for this tournament"));
        verify(tournamentStageRepository, never()).delete(any());
    }

    // --- Season auto-create (findOrCreateSeason via updateTournament seasonName) ---

    private Tournament tournamentFor(Organisation org) {
        return Tournament.builder()
                .id(UUID.randomUUID())
                .name("Season Test Tournament")
                .organiserOrg(org)
                .deleted(false)
                .categories(Collections.emptyList())
                .build();
    }

    private com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest seasonNameRequest(String seasonName) {
        com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest request = new com.athleticaos.backend.dtos.tournament.TournamentUpdateRequest();
        request.setSeasonName(seasonName);
        return request;
    }

    @Test
    void seasonName_reusesExistingActiveSeasonOfSameOrganiser() {
        Organisation org = Organisation.builder().id(UUID.randomUUID()).name("Org A").build();
        Tournament tournament = tournamentFor(org);
        Season existing = Season.builder().id(UUID.randomUUID()).name("2026").code("2026").organiser(org).build();

        when(tournamentRepository.findById(tournament.getId())).thenReturn(Optional.of(tournament));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));
        when(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(org.getId(), "2026")).thenReturn(List.of(existing));

        tournamentService.updateTournament(tournament.getId(), seasonNameRequest("  2026 "), null);

        assertSame(existing, tournament.getSeason());
        verify(seasonRepository, never()).save(any(Season.class));
        verify(seasonRepository, never()).existsByCode(any());
        verify(seasonRepository, never()).findAll();
    }

    @Test
    void seasonName_createsNewSeason_whenNoActiveMatch_egOnlyDeletedSeasonWithSameName() {
        // The repository query excludes deleted seasons, so a deleted "2026" yields no match here.
        Organisation org = Organisation.builder().id(UUID.randomUUID()).name("Org A").build();
        Tournament tournament = tournamentFor(org);

        when(tournamentRepository.findById(tournament.getId())).thenReturn(Optional.of(tournament));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));
        when(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(org.getId(), "2026")).thenReturn(Collections.emptyList());
        when(seasonRepository.existsByCode("2026")).thenReturn(false);
        when(seasonRepository.save(any(Season.class))).thenAnswer(inv -> inv.getArgument(0));

        tournamentService.updateTournament(tournament.getId(), seasonNameRequest("2026"), null);

        ArgumentCaptor<Season> captor = ArgumentCaptor.forClass(Season.class);
        verify(seasonRepository).save(captor.capture());
        Season created = captor.getValue();
        assertEquals("2026", created.getName());
        assertEquals("2026", created.getCode());
        assertSame(org, created.getOrganiser());
        assertSame(created, tournament.getSeason());
        verify(seasonRepository, never()).findAll();
    }

    @Test
    void seasonName_addsSuffixOnlyWhenCodeTakenByNonMatchingSeason() {
        Organisation org = Organisation.builder().id(UUID.randomUUID()).name("Org B").build();
        Tournament tournament = tournamentFor(org);

        when(tournamentRepository.findById(tournament.getId())).thenReturn(Optional.of(tournament));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));
        // Code "2026" is held by another organiser's season, which does not match this organiser
        when(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(org.getId(), "2026")).thenReturn(Collections.emptyList());
        when(seasonRepository.existsByCode(any())).thenAnswer(inv -> "2026".equals(inv.getArgument(0)));
        when(seasonRepository.save(any(Season.class))).thenAnswer(inv -> inv.getArgument(0));

        tournamentService.updateTournament(tournament.getId(), seasonNameRequest("2026"), null);

        ArgumentCaptor<Season> captor = ArgumentCaptor.forClass(Season.class);
        verify(seasonRepository).save(captor.capture());
        assertEquals("2026", captor.getValue().getName());
        assertTrue(captor.getValue().getCode().matches("2026-[0-9a-f]{6}"), captor.getValue().getCode());
        verify(seasonRepository, never()).findAll();
    }

    @Test
    void seasonName_nullOrganiser_doesNotThrowAndNeverMatchesExisting() {
        Tournament tournament = tournamentFor(null);

        when(tournamentRepository.findById(tournament.getId())).thenReturn(Optional.of(tournament));
        when(tournamentRepository.save(any(Tournament.class))).thenAnswer(inv -> inv.getArgument(0));
        when(seasonRepository.existsByCode("2026")).thenReturn(false);
        when(seasonRepository.save(any(Season.class))).thenAnswer(inv -> inv.getArgument(0));

        assertDoesNotThrow(() -> tournamentService.updateTournament(tournament.getId(), seasonNameRequest("2026"), null));

        verify(seasonRepository, never()).findActiveByOrganiserIdAndNameIgnoreCase(any(), any());
        verify(seasonRepository, never()).findAll();
        assertNotNull(tournament.getSeason());
        assertNull(tournament.getSeason().getOrganiser());
    }

    @Test
    void getAllTournaments_withContinentalLevelFilter_returnsMatchingTournaments() {
        UUID orgId = UUID.randomUUID();
        Organisation org = Organisation.builder().id(orgId).name("Asia Rugby").build();
        Tournament continental = Tournament.builder()
                .id(UUID.randomUUID())
                .name("Asia Rugby Championship")
                .organiserOrg(org)
                .level(com.athleticaos.backend.enums.TournamentLevel.CONTINENTAL.name())
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(3))
                .status(TournamentStatus.PUBLISHED)
                .categories(Collections.emptyList())
                .deleted(false)
                .build();
        Tournament national = Tournament.builder()
                .id(UUID.randomUUID())
                .name("National 7s")
                .organiserOrg(org)
                .level(com.athleticaos.backend.enums.TournamentLevel.NATIONAL.name())
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(1))
                .status(TournamentStatus.PUBLISHED)
                .categories(Collections.emptyList())
                .deleted(false)
                .build();

        when(accessScopeService.getAccessibleTournamentIds()).thenReturn(null);
        when(tournamentRepository.findAll()).thenReturn(List.of(continental, national));

        List<TournamentResponse> result = tournamentService.getAllTournaments("CONTINENTAL");

        assertEquals(1, result.size());
        assertEquals("Asia Rugby Championship", result.get(0).getName());
        assertEquals("CONTINENTAL", result.get(0).getLevel());
    }

    @Test
    void getTeamsByTournament_mapsTeamTypeAndCountryCode() {
        UUID tournamentId = UUID.randomUUID();
        Organisation org = Organisation.builder().id(UUID.randomUUID()).name("Malaysia Rugby").build();
        Team team = Team.builder()
                .id(UUID.randomUUID())
                .name("Malaysia XV")
                .slug("malaysia-xv")
                .organisation(org)
                .category("MENS")
                .ageGroup("SENIOR")
                .teamType(com.athleticaos.backend.enums.TeamType.NATIONAL)
                .countryCode("MY")
                .status("Active")
                .build();
        TournamentTeam tt = TournamentTeam.builder()
                .id(UUID.randomUUID())
                .team(team)
                .isActive(true)
                .build();

        when(tournamentTeamRepository.findByTournamentId(tournamentId)).thenReturn(List.of(tt));

        var teams = tournamentService.getTeamsByTournament(tournamentId);

        assertEquals(1, teams.size());
        assertEquals(com.athleticaos.backend.enums.TeamType.NATIONAL, teams.get(0).getTeamType());
        assertEquals("MY", teams.get(0).getCountryCode());
    }

    @Test
    void exportMatchesAndResults_includeFixtureRefColumnAndUseFeederRefs() {
        UUID tournamentId = UUID.randomUUID();
        LocalDate day1 = LocalDate.of(2026, 9, 10);
        Tournament tournament = Tournament.builder()
                .id(tournamentId)
                .name("KL 7s")
                .startDate(day1)
                .endDate(day1.plusDays(1))
                .build();

        com.athleticaos.backend.entities.TournamentVenue venueA = com.athleticaos.backend.entities.TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Pitch A")
                .shortName("A")
                .displayOrder(0)
                .deleted(false)
                .build();
        com.athleticaos.backend.entities.TournamentVenue venueB = com.athleticaos.backend.entities.TournamentVenue.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .name("Eva Field")
                .shortName("EVA")
                .displayOrder(1)
                .deleted(false)
                .build();

        TournamentStage stage = TournamentStage.builder()
                .id(UUID.randomUUID())
                .name("Knockout")
                .stageType(TournamentStageType.SEMI_FINAL)
                .build();

        Team tigers = Team.builder().id(UUID.randomUUID()).name("Tigers").build();
        Team lions = Team.builder().id(UUID.randomUUID()).name("Lions").build();

        UUID finalId = UUID.randomUUID();
        com.athleticaos.backend.entities.Match sf1 = com.athleticaos.backend.entities.Match.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .stage(stage)
                .homeTeam(tigers)
                .awayTeam(lions)
                .matchNumber(1)
                .matchCode("SF-1")
                .matchDate(day1)
                .kickOffTime(java.time.LocalTime.of(9, 0))
                .tournamentVenue(venueB)
                .venue("Eva Field")
                .status(com.athleticaos.backend.enums.MatchStatus.COMPLETED)
                .homeScore(14)
                .awayScore(7)
                .nextMatchIdForWinner(finalId)
                .winnerSlot("HOME")
                .build();

        com.athleticaos.backend.entities.Match unscheduledFeeder = com.athleticaos.backend.entities.Match.builder()
                .id(UUID.randomUUID())
                .tournament(tournament)
                .stage(stage)
                .homeTeam(lions)
                .awayTeam(tigers)
                .matchNumber(2)
                .matchCode("SF-2")
                .matchDate(null)
                .kickOffTime(null)
                .tournamentVenue(venueB)
                .venue("Eva Field")
                .status(com.athleticaos.backend.enums.MatchStatus.SCHEDULED)
                .nextMatchIdForLoser(finalId)
                .loserSlot("AWAY")
                .build();

        com.athleticaos.backend.entities.Match finalMatch = com.athleticaos.backend.entities.Match.builder()
                .id(finalId)
                .tournament(tournament)
                .stage(stage)
                .matchNumber(3)
                .matchCode("FINAL")
                .homeTeamPlaceholder("Winner SF-1")
                .awayTeamPlaceholder("Lose SF-2")
                .matchDate(day1)
                .kickOffTime(java.time.LocalTime.of(14, 0))
                .tournamentVenue(venueA)
                .venue("Pitch A")
                .status(com.athleticaos.backend.enums.MatchStatus.SCHEDULED)
                .build();

        when(tournamentRepository.findById(tournamentId)).thenReturn(Optional.of(tournament));
        when(accessScopeService.isTournamentInScope(tournament)).thenReturn(true);
        when(matchRepository.findByTournamentIdWithTeams(tournamentId))
                .thenReturn(List.of(sf1, unscheduledFeeder, finalMatch));
        when(venueRepository.findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId))
                .thenReturn(List.of(venueA, venueB));

        String matchesCsv = new String(tournamentService.exportMatches(tournamentId), java.nio.charset.StandardCharsets.UTF_8);
        String[] matchLines = matchesCsv.split("\n");
        assertEquals(4, matchLines.length);
        assertEquals("MatchNumber,FixtureRef,TournamentName,Category,Stage,HomeTeam,AwayTeam,Date,Time,Venue,Status", matchLines[0]);

        // Row 1: sf1 (09:00) -> D1-EVA-01
        String[] sf1Row = matchLines[1].split(",", -1);
        assertEquals(11, sf1Row.length);
        assertEquals("1", sf1Row[0]);
        assertEquals("D1-EVA-01", sf1Row[1]);

        // Row 2: finalMatch (14:00) -> D1-A01, Home uses ref without venue brackets, Away falls back to number + cross-venue
        String[] finalRow = matchLines[2].split(",", -1);
        assertEquals(11, finalRow.length);
        assertEquals("3", finalRow[0]);
        assertEquals("D1-A01", finalRow[1]);
        assertEquals("Winner D1-EVA-01", finalRow[5]);
        assertEquals("Lose 2 (Eva Field)", finalRow[6]);

        // Row 3: unscheduledFeeder (null date -> last) -> empty FixtureRef
        String[] unscheduledRow = matchLines[3].split(",", -1);
        assertEquals(11, unscheduledRow.length);
        assertEquals("2", unscheduledRow[0]);
        assertEquals("", unscheduledRow[1]);

        String resultsCsv = new String(tournamentService.exportResults(tournamentId), java.nio.charset.StandardCharsets.UTF_8);
        String[] resultLines = resultsCsv.split("\n");
        assertEquals("MatchNumber,FixtureRef,TournamentName,Category,Stage,HomeTeam,AwayTeam,Date,Time,Venue,Status,HomeScore,AwayScore", resultLines[0]);
        String[] sf1ResultRow = resultLines[1].split(",", -1);
        assertEquals(13, sf1ResultRow.length);
        assertEquals("D1-EVA-01", sf1ResultRow[1]);
        assertEquals("14", sf1ResultRow[11]);
        assertEquals("7", sf1ResultRow[12]);

        // One venue query per export (2 exports = 2 calls)
        verify(venueRepository, times(2))
                .findByTournamentIdAndDeletedFalseOrderByDisplayOrderAscNameAsc(tournamentId);
    }

    @Test
    void getTeamsByTournament_whenTeamLogoIsBlank_fallsBackToOrgLogoAndOwnLogoUrlIsNull() {
        UUID tournamentId = UUID.randomUUID();
        com.athleticaos.backend.entities.Organisation org = com.athleticaos.backend.entities.Organisation.builder()
                .id(UUID.randomUUID())
                .name("Org A")
                .logoUrl("/api/v1/uploads/org.png")
                .build();
        com.athleticaos.backend.entities.Team team = com.athleticaos.backend.entities.Team.builder()
                .id(UUID.randomUUID())
                .name("Team Blank Logo")
                .slug("team-blank-logo")
                .organisation(org)
                .category("MENS")
                .ageGroup("SENIOR")
                .logoUrl("   ")
                .status("Active")
                .build();
        com.athleticaos.backend.entities.TournamentTeam tt = com.athleticaos.backend.entities.TournamentTeam.builder()
                .id(UUID.randomUUID())
                .team(team)
                .build();

        when(tournamentTeamRepository.findByTournamentId(tournamentId)).thenReturn(List.of(tt));

        List<com.athleticaos.backend.dtos.team.TeamResponse> result = tournamentService.getTeamsByTournament(tournamentId);

        assertEquals(1, result.size());
        assertEquals("/api/v1/uploads/org.png", result.get(0).getLogoUrl());
        assertNull(result.get(0).getOwnLogoUrl());
    }
}
