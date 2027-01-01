package com.athleticaos.backend.controllers;

import com.athleticaos.backend.dtos.user.UserResponse;
import com.athleticaos.backend.dtos.audit.AuditLogResponse;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.User;
import com.athleticaos.backend.repositories.TeamRepository;
import com.athleticaos.backend.services.AccessScopeService;
import com.athleticaos.backend.services.AuditLogService;
import com.athleticaos.backend.services.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.context.annotation.Import;

@WebMvcTest(AuditController.class)
@Import(com.athleticaos.backend.security.SecurityConfig.class)
@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
public class AuditControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @MockitoBean
        private AuditLogService auditLogService;

        @MockitoBean
        private UserService userService;

        @MockitoBean
        private AccessScopeService accessScopeService;

        @MockitoBean
        private TeamRepository teamRepository;

        @MockitoBean
        private com.athleticaos.backend.security.JwtAuthenticationFilter jwtAuthenticationFilter;

        @MockitoBean
        private org.springframework.security.core.userdetails.UserDetailsService userDetailsService;

        @org.junit.jupiter.api.BeforeEach
        void setUp() throws Exception {
                org.mockito.Mockito.doAnswer(invocation -> {
                        jakarta.servlet.FilterChain chain = invocation.getArgument(2);
                        chain.doFilter(invocation.getArgument(0), invocation.getArgument(1));
                        return null;
                }).when(jwtAuthenticationFilter).doFilter(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "SUPER_ADMIN")
        @SuppressWarnings("null")
        void getRecentGlobal_SuperAdmin_ShouldSucceed() throws Exception {
                when(auditLogService.getRecentGlobal(any(Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                                                java.util.Collections.<AuditLogResponse>emptyList(),
                                                Pageable.ofSize(20), 0));

                mockMvc.perform(get("/api/v1/audit/recent/global"))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentGlobal_OrgAdmin_ShouldFail() throws Exception {
                // Ensure not treated as super admin by returning a non-null set
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(UUID.randomUUID()));

                mockMvc.perform(get("/api/v1/audit/recent/global"))
                                .andExpect(status().isForbidden());
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        @SuppressWarnings("null")
        void getRecentForOrg_AuthorizedOrgAdmin_ShouldSucceed() throws Exception {
                UUID orgId = UUID.randomUUID();
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(orgId));
                when(auditLogService.getRecentForOrg(eq(orgId), any(Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                                                java.util.Collections.<AuditLogResponse>emptyList(),
                                                Pageable.ofSize(20), 0));

                mockMvc.perform(get("/api/v1/audit/recent/org/" + orgId))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentForOrg_UnauthorizedOrgAdmin_ShouldFail() throws Exception {
                UUID orgId = UUID.randomUUID();
                UUID otherOrgId = UUID.randomUUID();
                // Return a set containing ONLY otherOrgId.
                // Controller logic: if (accessible != null && !accessible.contains(orgId)) ->
                // 403
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(otherOrgId));

                mockMvc.perform(get("/api/v1/audit/recent/org/" + orgId))
                                .andExpect(status().isForbidden());
        }

        @Test
        @WithMockUser(roles = "SUPER_ADMIN")
        @SuppressWarnings("null")
        void getRecentForOrg_SuperAdmin_ShouldSucceed() throws Exception {
                UUID orgId = UUID.randomUUID();
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null); // Super admin returns null or
                                                                                        // all
                when(auditLogService.getRecentForOrg(eq(orgId), any(Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                                                java.util.Collections.<AuditLogResponse>emptyList(),
                                                Pageable.ofSize(20), 0));

                mockMvc.perform(get("/api/v1/audit/recent/org/" + orgId))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(username = "user")
        @SuppressWarnings("null")
        void getRecentForUser_OwnLogs_ShouldSucceed() throws Exception {
                UUID userId = UUID.randomUUID();
                User currentUser = new User();
                currentUser.setId(userId);

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(auditLogService.getRecentForUser(eq(userId), any(Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                                                java.util.Collections.<AuditLogResponse>emptyList(),
                                                Pageable.ofSize(20), 0));

                mockMvc.perform(get("/api/v1/audit/recent/user/" + userId))
                                .andExpect(status().isOk());
        }

        @Test
        @WithMockUser(username = "admin", roles = "ORG_ADMIN")
        @SuppressWarnings("null")
        void getRecentForUser_OtherUserInAccessibleOrg_ShouldSucceed() throws Exception {
                UUID currentUserId = UUID.randomUUID();
                UUID targetUserId = UUID.randomUUID();
                UUID orgId = UUID.randomUUID();

                User currentUser = new User();
                currentUser.setId(currentUserId);

                // Use UserResponse for the target user as returned by getUserById
                UserResponse targetUserResponse = UserResponse.builder()
                                .id(targetUserId)
                                .organisationId(orgId)
                                .build();

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(userService.getUserById(targetUserId)).thenReturn(targetUserResponse);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(orgId));
                when(auditLogService.getRecentForUser(eq(targetUserId), any(Pageable.class)))
                                .thenReturn(new org.springframework.data.domain.PageImpl<>(
                                                java.util.Collections.<AuditLogResponse>emptyList(),
                                                Pageable.ofSize(20), 0));

                mockMvc.perform(get("/api/v1/audit/recent/user/" + targetUserId))
                                .andExpect(status().isOk());
        }

        private Page<AuditLogResponse> emptyAuditPage() {
                return new PageImpl<>(Collections.emptyList(), Pageable.ofSize(20), 0);
        }

        // --- /api/v1/audit/recent/entity ---

        @ParameterizedTest
        @ValueSource(strings = { "TEAM", "ORGANISATION", "PLAYER", "MATCH", "MATCH_EVENT" })
        @WithMockUser(roles = "SUPER_ADMIN")
        @SuppressWarnings("null")
        void getRecentForEntity_SuperAdminAnyType_ShouldSucceed(String entityType) throws Exception {
                UUID entityId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(true);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(null);
                when(auditLogService.getRecentForEntity(eq(entityType), eq(entityId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", entityType)
                                .param("entityId", entityId.toString()))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForEntity(eq(entityType), eq(entityId), any(Pageable.class));
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        @SuppressWarnings("null")
        void getRecentForEntity_OrgAdminTeamInScope_ShouldSucceed() throws Exception {
                UUID teamId = UUID.randomUUID();
                Team team = Team.builder().id(teamId).build();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(team));
                when(accessScopeService.isTeamInScope(team)).thenReturn(true);
                when(auditLogService.getRecentForEntity(eq("TEAM"), eq(teamId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForEntity(eq("TEAM"), eq(teamId), any(Pageable.class));
        }

        @Test
        @WithMockUser(roles = "CLUB_ADMIN")
        @SuppressWarnings("null")
        void getRecentForEntity_ClubAdminTeamInScope_ShouldSucceed() throws Exception {
                UUID teamId = UUID.randomUUID();
                Team team = Team.builder().id(teamId).build();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(team));
                when(accessScopeService.isTeamInScope(team)).thenReturn(true);
                when(auditLogService.getRecentForEntity(eq("TEAM"), eq(teamId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForEntity(eq("TEAM"), eq(teamId), any(Pageable.class));
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        @SuppressWarnings("null")
        void getRecentForEntity_OrgAdminOrganisationInScope_ShouldSucceed() throws Exception {
                UUID orgId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(accessScopeService.isOrganisationInScope(orgId)).thenReturn(true);
                when(auditLogService.getRecentForEntity(eq("ORGANISATION"), eq(orgId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "ORGANISATION")
                                .param("entityId", orgId.toString()))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForEntity(eq("ORGANISATION"), eq(orgId), any(Pageable.class));
        }

        @Test
        @WithMockUser(roles = "CLUB_ADMIN")
        @SuppressWarnings("null")
        void getRecentForEntity_ClubAdminOrganisationInScope_ShouldSucceed() throws Exception {
                UUID orgId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(accessScopeService.isOrganisationInScope(orgId)).thenReturn(true);
                when(auditLogService.getRecentForEntity(eq("ORGANISATION"), eq(orgId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "ORGANISATION")
                                .param("entityId", orgId.toString()))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForEntity(eq("ORGANISATION"), eq(orgId), any(Pageable.class));
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentForEntity_OrgAdminOrganisationOutsideScope_ShouldReturn403WithoutCallingAuditService()
                        throws Exception {
                UUID orgId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(accessScopeService.isOrganisationInScope(orgId)).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "ORGANISATION")
                                .param("entityId", orgId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "CLUB_ADMIN")
        void getRecentForEntity_ClubAdminOrganisationOutsideScope_ShouldReturn403WithoutCallingAuditService()
                        throws Exception {
                UUID orgId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(accessScopeService.isOrganisationInScope(orgId)).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "ORGANISATION")
                                .param("entityId", orgId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentForEntity_OrgAdminTeamOutsideScope_ShouldReturn403WithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();
                Team team = Team.builder().id(teamId).build();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(team));
                when(accessScopeService.isTeamInScope(team)).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "CLUB_ADMIN")
        void getRecentForEntity_ClubAdminTeamOutsideScope_ShouldReturn403WithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();
                Team team = Team.builder().id(teamId).build();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.of(team));
                when(accessScopeService.isTeamInScope(team)).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentForEntity_OrgAdminUnknownTeam_ShouldReturn403WithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.empty());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "CLUB_ADMIN")
        void getRecentForEntity_ClubAdminUnknownTeam_ShouldReturn403WithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);
                when(teamRepository.findByIdWithOrganisation(teamId)).thenReturn(Optional.empty());

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = { "PLAYER", "MATCH", "MATCH_EVENT", "team", "organisation" })
        @WithMockUser(roles = "ORG_ADMIN")
        void getRecentForEntity_OrgAdminDisallowedTypes_ShouldReturn403WithoutCallingAuditService(String entityType)
                        throws Exception {
                UUID entityId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", entityType)
                                .param("entityId", entityId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @ParameterizedTest
        @ValueSource(strings = { "PLAYER", "MATCH", "MATCH_EVENT", "team", "organisation" })
        @WithMockUser(roles = "CLUB_ADMIN")
        void getRecentForEntity_ClubAdminDisallowedTypes_ShouldReturn403WithoutCallingAuditService(String entityType)
                        throws Exception {
                UUID entityId = UUID.randomUUID();
                when(accessScopeService.isSuperAdmin()).thenReturn(false);

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", entityType)
                                .param("entityId", entityId.toString()))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        @WithMockUser(roles = "COACH")
        void getRecentForEntity_NonAdminUser_ShouldReturn403WithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden());

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        @Test
        void getRecentForEntity_Unauthenticated_ShouldBeRefusedWithoutCallingAuditService() throws Exception {
                UUID teamId = UUID.randomUUID();

                mockMvc.perform(get("/api/v1/audit/recent/entity")
                                .param("entityType", "TEAM")
                                .param("entityId", teamId.toString()))
                                .andExpect(status().isForbidden());

                verify(auditLogService, never()).getRecentForEntity(any(), any(), any());
        }

        // --- /api/v1/audit/recent/user/{userId} ---

        @Test
        @WithMockUser(username = "player", roles = "PLAYER")
        void getRecentForUser_OtherUserInSameOrgWithoutAdminRole_ShouldReturn403BeforeLookingUpTargetUser()
                        throws Exception {
                UUID currentUserId = UUID.randomUUID();
                UUID targetUserId = UUID.randomUUID();
                UUID orgId = UUID.randomUUID();

                User currentUser = new User();
                currentUser.setId(currentUserId);

                UserResponse targetUserResponse = UserResponse.builder()
                                .id(targetUserId)
                                .organisationId(orgId)
                                .build();

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(orgId));
                when(userService.getUserById(targetUserId)).thenReturn(targetUserResponse);

                mockMvc.perform(get("/api/v1/audit/recent/user/" + targetUserId))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(userService, never()).getUserById(any());
                verify(auditLogService, never()).getRecentForUser(any(), any());
        }

        @Test
        @WithMockUser(username = "clubadmin", roles = "CLUB_ADMIN")
        @SuppressWarnings("null")
        void getRecentForUser_ClubAdminOtherUserInScope_ShouldSucceed() throws Exception {
                UUID currentUserId = UUID.randomUUID();
                UUID targetUserId = UUID.randomUUID();
                UUID orgId = UUID.randomUUID();

                User currentUser = new User();
                currentUser.setId(currentUserId);

                UserResponse targetUserResponse = UserResponse.builder()
                                .id(targetUserId)
                                .organisationId(orgId)
                                .build();

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(userService.getUserById(targetUserId)).thenReturn(targetUserResponse);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(orgId));
                when(auditLogService.getRecentForUser(eq(targetUserId), any(Pageable.class)))
                                .thenReturn(emptyAuditPage());

                mockMvc.perform(get("/api/v1/audit/recent/user/" + targetUserId))
                                .andExpect(status().isOk());

                verify(auditLogService).getRecentForUser(eq(targetUserId), any(Pageable.class));
        }

        @Test
        @WithMockUser(username = "admin", roles = "ORG_ADMIN")
        void getRecentForUser_OrgAdminOtherUserOutsideScope_ShouldReturn403WithoutCallingAuditService()
                        throws Exception {
                UUID currentUserId = UUID.randomUUID();
                UUID targetUserId = UUID.randomUUID();
                UUID adminOrgId = UUID.randomUUID();
                UUID otherOrgId = UUID.randomUUID();

                User currentUser = new User();
                currentUser.setId(currentUserId);

                UserResponse targetUserResponse = UserResponse.builder()
                                .id(targetUserId)
                                .organisationId(otherOrgId)
                                .build();

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(userService.getUserById(targetUserId)).thenReturn(targetUserResponse);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(adminOrgId));

                mockMvc.perform(get("/api/v1/audit/recent/user/" + targetUserId))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForUser(any(), any());
        }

        @Test
        @WithMockUser(username = "clubadmin", roles = "CLUB_ADMIN")
        void getRecentForUser_ClubAdminOtherUserOutsideScope_ShouldReturn403WithoutCallingAuditService()
                        throws Exception {
                UUID currentUserId = UUID.randomUUID();
                UUID targetUserId = UUID.randomUUID();
                UUID adminOrgId = UUID.randomUUID();
                UUID otherOrgId = UUID.randomUUID();

                User currentUser = new User();
                currentUser.setId(currentUserId);

                UserResponse targetUserResponse = UserResponse.builder()
                                .id(targetUserId)
                                .organisationId(otherOrgId)
                                .build();

                when(userService.getCurrentUser()).thenReturn(currentUser);
                when(userService.getUserById(targetUserId)).thenReturn(targetUserResponse);
                when(userService.getAccessibleOrgIdsForCurrentUser()).thenReturn(Set.of(adminOrgId));

                mockMvc.perform(get("/api/v1/audit/recent/user/" + targetUserId))
                                .andExpect(status().isForbidden())
                                .andExpect(content().string(""));

                verify(auditLogService, never()).getRecentForUser(any(), any());
        }
}
