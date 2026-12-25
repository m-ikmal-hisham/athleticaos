package com.athleticaos.backend.services.impl;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.dtos.match.MatchEventResponse;
import com.athleticaos.backend.dtos.match.MatchEventUpdateRequest;
import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Role;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.entities.User;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.entities.MatchOfficial;
import com.athleticaos.backend.entities.OfficialRegistry;
import com.athleticaos.backend.repositories.MatchEventRepository;
import com.athleticaos.backend.repositories.MatchOfficialRepository;
import com.athleticaos.backend.repositories.MatchRepository;
import com.athleticaos.backend.repositories.PlayerRepository;
import com.athleticaos.backend.repositories.PlayerTeamRepository;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.repositories.TournamentPlayerRepository;
import com.athleticaos.backend.services.MatchService;
import com.athleticaos.backend.services.PlayerSuspensionService;
import com.athleticaos.backend.services.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Scores keyed in against a team with no lineup (CR-08) get their player attached later through
 * the event edit endpoint.
 */
@ExtendWith(MockitoExtension.class)
class MatchEventServiceImplTest {

    @Mock private MatchEventRepository matchEventRepository;
    @Mock private MatchRepository matchRepository;
    @Mock private TeamRepository teamRepository;
    @Mock private PlayerRepository playerRepository;
    @Mock private PlayerTeamRepository playerTeamRepository;
    @Mock private TournamentPlayerRepository tournamentPlayerRepository;
    @Mock private AuditLogger auditLogger;
    @Mock private PlayerSuspensionService suspensionService;
    @Mock private MatchService matchService;
    @Mock private UserService userService;
    @Mock private MatchOfficialRepository matchOfficialRepository;
    @Mock private com.athleticaos.backend.services.AccessScopeService accessScopeService;

    @InjectMocks
    private MatchEventServiceImpl service;

    private Team team;
    private Match match;
    private MatchEvent teamOnlyTry;
    private Player player;

    @BeforeEach
    void setUp() {
        lenient().when(accessScopeService.canWriteMatch(any(Match.class))).thenReturn(true);
        lenient().when(accessScopeService.canWriteMatch(any(UUID.class))).thenReturn(true);
        Tournament tournament = Tournament.builder().id(UUID.randomUUID()).name("Carnival").build();
        team = Team.builder().id(UUID.randomUUID()).name("Home XV").build();
        match = Match.builder().id(UUID.randomUUID()).tournament(tournament).homeTeam(team).build();
        teamOnlyTry = MatchEvent.builder()
                .id(UUID.randomUUID())
                .match(match)
                .team(team)
                .eventType(MatchEventType.TRY)
                .minute(12)
                .createdAt(LocalDateTime.now())
                .build();
        player = Player.builder()
                .id(UUID.randomUUID())
                .person(Person.builder().firstName("Alex").lastName("Test").build())
                .build();

        User admin = User.builder().id(UUID.randomUUID())
                .roles(Set.of(Role.builder().name("ROLE_SUPER_ADMIN").build()))
                .build();
        lenient().when(userService.getCurrentUser()).thenReturn(admin);
        lenient().when(matchEventRepository.findById(teamOnlyTry.getId())).thenReturn(Optional.of(teamOnlyTry));
        lenient().when(matchEventRepository.saveAndFlush(any(MatchEvent.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private MatchEventUpdateRequest withPlayer(UUID playerId) {
        MatchEventUpdateRequest request = new MatchEventUpdateRequest();
        request.setPlayerId(playerId);
        return request;
    }

    @Test
    void attachesARosterPlayerToATeamOnlyScore() {
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(true);

        MatchEventResponse response = service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null);

        assertThat(teamOnlyTry.getPlayer()).isSameAs(player);
        assertThat(response.getPlayerName()).isEqualTo("Alex Test");
        assertThat(teamOnlyTry.getMinute()).isEqualTo(12);
        verify(matchService).recalculateMatchScores(match.getId());
    }

    @Test
    void acceptsAPlayerOnlyInTheTournamentSquad() {
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(false);
        when(tournamentPlayerRepository.findByTournamentIdAndTeamIdAndPlayerId(
                match.getTournament().getId(), team.getId(), player.getId()))
                .thenReturn(Optional.of(new com.athleticaos.backend.entities.TournamentPlayer()));

        service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null);

        assertThat(teamOnlyTry.getPlayer()).isSameAs(player);
    }

    @Test
    void rejectsAPlayerFromAnotherTeam() {
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(false);
        when(tournamentPlayerRepository.findByTournamentIdAndTeamIdAndPlayerId(
                match.getTournament().getId(), team.getId(), player.getId()))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Alex Test is not in Home XV's roster or squad for this tournament. Add them to the squad first, then try again.");
        assertThat(teamOnlyTry.getPlayer()).isNull();
        verify(matchEventRepository, never()).saveAndFlush(any());
    }

    @Test
    void anExplicitNullTakesThePlayerOffAgain() {
        teamOnlyTry.setPlayer(player);

        service.updateEvent(teamOnlyTry.getId(), withPlayer(null), null);

        assertThat(teamOnlyTry.getPlayer()).isNull();
    }

    @Test
    void aMinuteOnlyEditLeavesThePlayerAlone() {
        teamOnlyTry.setPlayer(player);
        MatchEventUpdateRequest request = new MatchEventUpdateRequest();
        request.setMinute(15);

        service.updateEvent(teamOnlyTry.getId(), request, null);

        assertThat(teamOnlyTry.getPlayer()).isSameAs(player);
        assertThat(teamOnlyTry.getMinute()).isEqualTo(15);
        verify(playerRepository, never()).findById(any());
    }

    @Test
    void afterTheGracePeriodAnUnassignedNonAdminCannotAttachAPlayer() {
        teamOnlyTry.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        User scorer = User.builder().id(UUID.randomUUID())
                .roles(Set.of(Role.builder().name("ROLE_ORG_ADMIN").build()))
                .build();
        when(userService.getCurrentUser()).thenReturn(scorer);
        when(matchOfficialRepository.findByMatchId(match.getId())).thenReturn(java.util.List.of());

        assertThatThrownBy(() -> service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Grace period expired");
        assertThat(teamOnlyTry.getPlayer()).isNull();
    }

    @Test
    void addEventToMatch_whenCallerCannotWriteMatch_throwsEntityNotFoundException_andSavesNothing() {
        when(accessScopeService.canWriteMatch(any(Match.class))).thenReturn(false);
        when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));

        com.athleticaos.backend.dtos.match.MatchEventCreateRequest request = new com.athleticaos.backend.dtos.match.MatchEventCreateRequest();
        request.setEventType(MatchEventType.TRY);
        request.setMinute(10);
        request.setTeamId(team.getId());

        assertThatThrownBy(() -> service.addEventToMatch(match.getId(), request, null))
                .isInstanceOf(jakarta.persistence.EntityNotFoundException.class)
                .hasMessageContaining("Match not found");

        verify(matchEventRepository, never()).save(any());
        verify(matchEventRepository, never()).saveAndFlush(any());
    }

    @Test
    void userWithOnlyRoleMatchManagerIsNotPrivilegedForLockedEvent_editRefused() {
        teamOnlyTry.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        User matchManagerUser = User.builder().id(UUID.randomUUID())
                .roles(Set.of(Role.builder().name("ROLE_MATCH_MANAGER").build()))
                .build();
        when(userService.getCurrentUser()).thenReturn(matchManagerUser);
        when(accessScopeService.isTournamentInScope(match.getTournament())).thenReturn(false);
        when(matchOfficialRepository.findByMatchId(match.getId())).thenReturn(java.util.List.of());

        assertThatThrownBy(() -> service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Grace period expired and no override permissions");
    }

    @Test
    void userWithOnlyRoleMatchManagerIsNotPrivilegedForLockedEvent_deleteRefused() {
        teamOnlyTry.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        User matchManagerUser = User.builder().id(UUID.randomUUID())
                .roles(Set.of(Role.builder().name("ROLE_MATCH_MANAGER").build()))
                .build();
        when(userService.getCurrentUser()).thenReturn(matchManagerUser);
        when(accessScopeService.isTournamentInScope(match.getTournament())).thenReturn(false);

        assertThatThrownBy(() -> service.deleteEvent(teamOnlyTry.getId(), null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Grace period expired and no override permissions");
    }

    @Test
    void userWithAssignedRoleMatchManagerOnMatchCanEditLockedEvent() {
        teamOnlyTry.setCreatedAt(LocalDateTime.now().minusMinutes(30));
        User officialUser = User.builder().id(UUID.randomUUID())
                .roles(Set.of(Role.builder().name("ROLE_CLUB_ADMIN").build()))
                .build();
        when(userService.getCurrentUser()).thenReturn(officialUser);
        when(accessScopeService.isTournamentInScope(match.getTournament())).thenReturn(false);

        OfficialRegistry registry = OfficialRegistry.builder()
                .id(UUID.randomUUID())
                .user(officialUser)
                .build();
        MatchOfficial assignment = MatchOfficial.builder()
                .id(UUID.randomUUID())
                .match(match)
                .official(registry)
                .assignedRole("MATCH_MANAGER")
                .isConfirmed(true)
                .build();
        when(matchOfficialRepository.findByMatchId(match.getId())).thenReturn(java.util.List.of(assignment));
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(true);

        MatchEventResponse response = service.updateEvent(teamOnlyTry.getId(), withPlayer(player.getId()), null);

        assertThat(teamOnlyTry.getPlayer()).isSameAs(player);
        assertThat(response.getPlayerName()).isEqualTo("Alex Test");
    }

    @Test
    void getEventsForMatch_preservesInjuryEventsAndRawNotesForAdmin() {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        "admin@test.com", "pw",
                        java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_ORG_ADMIN"))));
        try {
            lenient().when(matchRepository.existsById(match.getId())).thenReturn(true);
            lenient().when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));
            lenient().when(accessScopeService.canReadMatch(match.getId())).thenReturn(true);
            lenient().when(accessScopeService.canReadMatch(match)).thenReturn(true);
            lenient().when(accessScopeService.canWriteMatch(match)).thenReturn(true);
            MatchEvent injury = MatchEvent.builder()
                    .id(UUID.randomUUID())
                    .match(match)
                    .team(team)
                    .player(player)
                    .eventType(MatchEventType.INJURY)
                    .minute(24)
                    .notes("Ankle sprain - taped on sideline")
                    .createdAt(LocalDateTime.now())
                    .build();
            MatchEvent other = MatchEvent.builder()
                    .id(UUID.randomUUID())
                    .match(match)
                    .team(team)
                    .eventType(MatchEventType.OTHER)
                    .minute(30)
                    .notes("Internal referee remark")
                    .createdAt(LocalDateTime.now())
                    .build();
            when(matchEventRepository.findByMatchId(match.getId())).thenReturn(java.util.List.of(injury, other));

            java.util.List<MatchEventResponse> responses = service.getEventsForMatch(match.getId());

            assertThat(responses).hasSize(2);
            assertThat(responses.get(0).getEventType()).isEqualTo("INJURY");
            assertThat(responses.get(0).getNotes()).isEqualTo("Ankle sprain - taped on sideline");
            assertThat(responses.get(0).getPlayerName()).isEqualTo("Alex Test");
            assertThat(responses.get(1).getEventType()).isEqualTo("OTHER");
            assertThat(responses.get(1).getNotes()).isEqualTo("Internal referee remark");
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void getEventsForMatch_hidesInjuryOtherAndNotesFromParticipatingClubAdmin() {
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        "club@test.com", "pw",
                        java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_CLUB_ADMIN"))));
        try {
            lenient().when(matchRepository.existsById(match.getId())).thenReturn(true);
            lenient().when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));
            lenient().when(accessScopeService.canReadMatch(match.getId())).thenReturn(true);
            lenient().when(accessScopeService.canReadMatch(match)).thenReturn(true);
            lenient().when(accessScopeService.canWriteMatch(match)).thenReturn(false);

            Player incoming = Player.builder()
                    .id(UUID.randomUUID())
                    .person(Person.builder().firstName("Bala").lastName("Subra").build())
                    .build();
            MatchEvent tryEvent = MatchEvent.builder()
                    .id(UUID.randomUUID()).match(match).team(team).player(player)
                    .eventType(MatchEventType.TRY).minute(10).notes("Corner try").createdAt(LocalDateTime.now()).build();
            MatchEvent injuryEvent = MatchEvent.builder()
                    .id(UUID.randomUUID()).match(match).team(team).player(player)
                    .eventType(MatchEventType.INJURY).minute(15).notes("Concussion").createdAt(LocalDateTime.now()).build();
            MatchEvent otherEvent = MatchEvent.builder()
                    .id(UUID.randomUUID()).match(match).team(team)
                    .eventType(MatchEventType.OTHER).minute(20).notes("Private note").createdAt(LocalDateTime.now()).build();
            MatchEvent subEvent = MatchEvent.builder()
                    .id(UUID.randomUUID()).match(match).team(team).player(player).relatedPlayer(incoming)
                    .eventType(MatchEventType.SUBSTITUTION).minute(35).notes("OUT: Alex Test | IN: Bala Subra")
                    .createdAt(LocalDateTime.now()).build();
            MatchEvent autoRed = MatchEvent.builder()
                    .id(UUID.randomUUID()).match(match).team(team).player(player)
                    .eventType(MatchEventType.RED_CARD).minute(50)
                    .notes(com.athleticaos.backend.utils.MatchEventNotes.AUTOMATIC_RED_CARD_NOTE)
                    .createdAt(LocalDateTime.now()).build();
            when(matchEventRepository.findByMatchId(match.getId()))
                    .thenReturn(java.util.List.of(tryEvent, injuryEvent, otherEvent, subEvent, autoRed));

            java.util.List<MatchEventResponse> responses = service.getEventsForMatch(match.getId());

            assertThat(responses).extracting(MatchEventResponse::getEventType)
                    .containsExactly("TRY", "SUBSTITUTION", "RED_CARD");
            assertThat(responses).allSatisfy(r -> assertThat(r.getNotes()).isNull());
            // Substitution still carries both names via playerName + playerInName without notes
            assertThat(responses.get(1).getPlayerName()).isEqualTo("Alex Test");
            assertThat(responses.get(1).getPlayerInName()).isEqualTo("Bala Subra");
            // Automatic red card still carries secondYellow=true without notes
            assertThat(responses.get(2).isSecondYellow()).isTrue();
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }

    @Test
    void getEventsForMatch_hidesInjuryOtherAndNotesFromAssignedOfficialWithoutEditRole() {
        for (String nonEditRole : java.util.List.of("ROLE_OFFICIAL", "ROLE_MATCH_MANAGER")) {
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                    new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                            "official@test.com", "pw",
                            java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(nonEditRole))));
            try {
                lenient().when(matchRepository.existsById(match.getId())).thenReturn(true);
                lenient().when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));
                lenient().when(accessScopeService.canReadMatch(match.getId())).thenReturn(true);
                lenient().when(accessScopeService.canReadMatch(match)).thenReturn(true);
                lenient().when(accessScopeService.canWriteMatch(match)).thenReturn(true);

                MatchEvent tryEvent = MatchEvent.builder()
                        .id(UUID.randomUUID()).match(match).team(team).player(player)
                        .eventType(MatchEventType.TRY).minute(10).notes("Corner try").createdAt(LocalDateTime.now()).build();
                MatchEvent injuryEvent = MatchEvent.builder()
                        .id(UUID.randomUUID()).match(match).team(team).player(player)
                        .eventType(MatchEventType.INJURY).minute(15).notes("Concussion").createdAt(LocalDateTime.now()).build();
                MatchEvent otherEvent = MatchEvent.builder()
                        .id(UUID.randomUUID()).match(match).team(team)
                        .eventType(MatchEventType.OTHER).minute(20).notes("Private note").createdAt(LocalDateTime.now()).build();
                MatchEvent subLegacy = MatchEvent.builder()
                        .id(UUID.randomUUID()).match(match).team(team).player(player)
                        .eventType(MatchEventType.SUBSTITUTION).minute(40)
                        .notes("OUT: Alex Test | IN: Legacy Incoming").createdAt(LocalDateTime.now()).build();
                MatchEvent autoRed = MatchEvent.builder()
                        .id(UUID.randomUUID()).match(match).team(team).player(player)
                        .eventType(MatchEventType.RED_CARD).minute(55)
                        .notes(com.athleticaos.backend.utils.MatchEventNotes.AUTOMATIC_RED_CARD_NOTE)
                        .createdAt(LocalDateTime.now()).build();
                when(matchEventRepository.findByMatchId(match.getId()))
                        .thenReturn(java.util.List.of(tryEvent, injuryEvent, otherEvent, subLegacy, autoRed));

                java.util.List<MatchEventResponse> responses = service.getEventsForMatch(match.getId());

                assertThat(responses)
                        .as("Role %s with canWriteMatch=true must not see INJURY/OTHER", nonEditRole)
                        .extracting(MatchEventResponse::getEventType)
                        .containsExactly("TRY", "SUBSTITUTION", "RED_CARD");
                assertThat(responses).allSatisfy(r -> assertThat(r.getNotes()).isNull());
                assertThat(responses.get(1).getPlayerName()).isEqualTo("Alex Test");
                assertThat(responses.get(1).getPlayerInName()).isEqualTo("Legacy Incoming");
                assertThat(responses.get(2).isSecondYellow()).isTrue();
            } finally {
                org.springframework.security.core.context.SecurityContextHolder.clearContext();
            }
        }
    }

    @Test
    void addEventToMatch_secondYellowCreatesAutomaticRedCardWithSharedNoteText() {
        when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));
        when(teamRepository.findById(team.getId())).thenReturn(Optional.of(team));
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(true);
        when(matchEventRepository.countByMatchIdAndPlayerIdAndEventType(match.getId(), player.getId(), MatchEventType.YELLOW_CARD))
                .thenReturn(2L);
        when(matchEventRepository.countByMatchIdAndPlayerIdAndEventType(match.getId(), player.getId(), MatchEventType.RED_CARD))
                .thenReturn(0L);
        when(suspensionService.getPlayerActiveSuspensions(match.getTournament().getId(), player.getId()))
                .thenReturn(java.util.List.of());

        com.athleticaos.backend.dtos.match.MatchEventCreateRequest request = new com.athleticaos.backend.dtos.match.MatchEventCreateRequest();
        request.setTeamId(team.getId());
        request.setPlayerId(player.getId());
        request.setEventType(MatchEventType.YELLOW_CARD);
        request.setMinute(52);

        service.addEventToMatch(match.getId(), request, null);

        org.mockito.ArgumentCaptor<MatchEvent> savedCaptor = org.mockito.ArgumentCaptor.forClass(MatchEvent.class);
        verify(matchEventRepository, org.mockito.Mockito.times(2)).saveAndFlush(savedCaptor.capture());
        MatchEvent autoRed = savedCaptor.getAllValues().get(1);
        assertThat(autoRed.getEventType()).isEqualTo(MatchEventType.RED_CARD);
        assertThat(autoRed.getNotes()).isEqualTo(com.athleticaos.backend.utils.MatchEventNotes.AUTOMATIC_RED_CARD_NOTE);
    }

    @Test
    void addEventToMatch_automaticRedCardNoteSkipsDuplicateRedCardSuspension() {
        when(matchRepository.findById(match.getId())).thenReturn(Optional.of(match));
        when(teamRepository.findById(team.getId())).thenReturn(Optional.of(team));
        when(playerRepository.findById(player.getId())).thenReturn(Optional.of(player));
        when(playerTeamRepository.existsByPlayerIdAndTeamId(player.getId(), team.getId())).thenReturn(true);

        com.athleticaos.backend.dtos.match.MatchEventCreateRequest request = new com.athleticaos.backend.dtos.match.MatchEventCreateRequest();
        request.setTeamId(team.getId());
        request.setPlayerId(player.getId());
        request.setEventType(MatchEventType.RED_CARD);
        request.setMinute(52);
        request.setNotes(com.athleticaos.backend.utils.MatchEventNotes.AUTOMATIC_RED_CARD_NOTE);

        service.addEventToMatch(match.getId(), request, null);

        verify(suspensionService, never()).createSuspension(any(), any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyInt());
    }
}
