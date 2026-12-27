package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.TournamentTeam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface TournamentTeamRepository extends JpaRepository<TournamentTeam, UUID> {
    java.util.List<TournamentTeam> findByTournamentId(UUID tournamentId);

    java.util.Optional<TournamentTeam> findByTournamentIdAndTeamId(UUID tournamentId, UUID teamId);

    java.util.Optional<TournamentTeam> findFirstByTournamentIdAndTeamId(UUID tournamentId, UUID teamId);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE TournamentTeam tt SET tt.deleted = true WHERE tt.tournament.id = :tournamentId")
    void softDeleteByTournamentId(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tt FROM TournamentTeam tt JOIN FETCH tt.team t LEFT JOIN FETCH t.organisation LEFT JOIN FETCH tt.category WHERE tt.tournament.id = :tournamentId AND tt.isActive = true AND tt.deleted = false")
    java.util.List<TournamentTeam> findByTournamentIdWithTeamAndOrganisation(
            @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tt FROM TournamentTeam tt JOIN FETCH tt.tournament t JOIN FETCH tt.team team LEFT JOIN FETCH team.organisation LEFT JOIN FETCH tt.category WHERE t.id = :tournamentId AND tt.isActive = true AND tt.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    java.util.List<TournamentTeam> findPublicByTournamentIdWithTeamAndOrganisation(
            @org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId);

    long countByTournamentIdAndIsActiveTrueAndDeletedFalse(UUID tournamentId);

    @org.springframework.data.jpa.repository.Query("SELECT tt.tournament FROM TournamentTeam tt WHERE tt.team.id = :teamId AND tt.isActive = true AND tt.deleted = false")
    java.util.List<com.athleticaos.backend.entities.Tournament> findActiveTournamentsByTeamId(@org.springframework.data.repository.query.Param("teamId") UUID teamId);

    @org.springframework.data.jpa.repository.Query("SELECT t FROM TournamentTeam tt JOIN tt.tournament t WHERE tt.team.id = :teamId AND tt.isActive = true AND tt.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    java.util.List<com.athleticaos.backend.entities.Tournament> findPublicActiveTournamentsByTeamId(@org.springframework.data.repository.query.Param("teamId") UUID teamId);

    @org.springframework.data.jpa.repository.Query("SELECT tt.team.id, t FROM TournamentTeam tt JOIN tt.tournament t WHERE tt.isActive = true AND tt.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    java.util.List<Object[]> findActiveTournamentsGroupedByTeam();

    /** Same as findActiveTournamentsGroupedByTeam, restricted to the given teams (one page of the directory). */
    @org.springframework.data.jpa.repository.Query("SELECT tt.team.id, t FROM TournamentTeam tt JOIN tt.tournament t WHERE tt.team.id IN :teamIds AND tt.isActive = true AND tt.deleted = false AND " + com.athleticaos.backend.utils.PublicTournamentRules.JPQL_IS_PUBLIC_T)
    java.util.List<Object[]> findActiveTournamentsGroupedByTeamIds(@org.springframework.data.repository.query.Param("teamIds") java.util.Collection<UUID> teamIds);

    @org.springframework.data.jpa.repository.Query("SELECT tt.team.id, tt.tournament FROM TournamentTeam tt WHERE tt.team.id IN :teamIds AND tt.isActive = true AND tt.deleted = false")
    java.util.List<Object[]> findActiveTournamentsForTeamIds(@org.springframework.data.repository.query.Param("teamIds") java.util.Collection<UUID> teamIds);

    @org.springframework.data.jpa.repository.Query("SELECT CASE WHEN COUNT(tt) > 0 THEN TRUE ELSE FALSE END FROM TournamentTeam tt " +
            "WHERE tt.tournament.id = :tournamentId AND tt.team.organisation.id IN :orgIds AND tt.isActive = true AND tt.deleted = false")
    boolean existsByTournamentIdAndTeamOrganisationIdIn(@org.springframework.data.repository.query.Param("tournamentId") UUID tournamentId,
                                                       @org.springframework.data.repository.query.Param("orgIds") java.util.Collection<UUID> orgIds);

    @org.springframework.data.jpa.repository.Query("SELECT DISTINCT tt.tournament.id FROM TournamentTeam tt " +
            "WHERE tt.team.organisation.id IN :orgIds AND tt.isActive = true AND tt.deleted = false")
    java.util.List<UUID> findTournamentIdsByTeamOrganisationIdIn(@org.springframework.data.repository.query.Param("orgIds") java.util.Collection<UUID> orgIds);
}
