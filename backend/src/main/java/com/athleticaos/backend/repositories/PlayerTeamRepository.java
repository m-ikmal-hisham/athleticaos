package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.PlayerTeam;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PlayerTeamRepository extends JpaRepository<PlayerTeam, UUID> {

    @Query("SELECT pt FROM PlayerTeam pt WHERE pt.team.id = :teamId AND pt.isActive = true AND pt.player.deleted = false")
    List<PlayerTeam> findByTeamIdAndIsActiveTrue(@Param("teamId") UUID teamId);

    List<PlayerTeam> findByPlayerId(UUID playerId);

    @Query("SELECT pt FROM PlayerTeam pt JOIN FETCH pt.team t LEFT JOIN FETCH t.organisation WHERE pt.player.id = :playerId AND pt.isActive = true AND pt.player.deleted = false")
    List<PlayerTeam> findByPlayerIdAndIsActiveTrue(@Param("playerId") UUID playerId);

    @Query("SELECT pt FROM PlayerTeam pt WHERE pt.player.id = :playerId AND pt.team.id = :teamId AND pt.player.deleted = false")
    Optional<PlayerTeam> findByPlayerIdAndTeamId(@Param("playerId") UUID playerId, @Param("teamId") UUID teamId);

    @Query("SELECT CASE WHEN COUNT(pt) > 0 THEN true ELSE false END FROM PlayerTeam pt WHERE pt.player.id = :playerId AND pt.team.id = :teamId AND pt.player.deleted = false")
    boolean existsByPlayerIdAndTeamId(@Param("playerId") UUID playerId, @Param("teamId") UUID teamId);

    @Query("SELECT pt FROM PlayerTeam pt JOIN FETCH pt.player p JOIN FETCH p.person WHERE pt.team.id = :teamId AND pt.isActive = true AND p.deleted = false")
    List<PlayerTeam> findActiveRosterByTeamId(@Param("teamId") UUID teamId);

    @Query("SELECT pt FROM PlayerTeam pt WHERE pt.player.id = :playerId AND pt.isActive = true AND pt.player.deleted = false")
    List<PlayerTeam> findActiveTeamsByPlayerId(@Param("playerId") UUID playerId);

    @Query("SELECT DISTINCT pt.player FROM PlayerTeam pt WHERE pt.team.organisation.id IN :orgIds AND pt.isActive = true AND pt.player.deleted = false ORDER BY pt.player.createdAt DESC")
    List<com.athleticaos.backend.entities.Player> findPlayersByOrganisationIds(
            @Param("orgIds") java.util.Set<UUID> orgIds);

    @Query("SELECT COUNT(DISTINCT pt.player) FROM PlayerTeam pt WHERE pt.team.organisation.id IN :orgIds AND pt.isActive = true AND pt.player.deleted = false")
    long countPlayersByOrganisationIds(@Param("orgIds") java.util.Set<UUID> orgIds);

    /** Same as findPlayersByOrganisationIds, but loads each player's person in the same query. */
    @Query("SELECT DISTINCT p FROM PlayerTeam pt JOIN pt.player p JOIN FETCH p.person WHERE pt.team.organisation.id IN :orgIds AND pt.isActive = true AND p.deleted = false ORDER BY p.createdAt DESC")
    List<com.athleticaos.backend.entities.Player> findPlayersWithPersonByOrganisationIds(
            @Param("orgIds") java.util.Collection<UUID> orgIds);

    @Query("SELECT DISTINCT p FROM PlayerTeam pt JOIN pt.player p JOIN FETCH p.person WHERE pt.team.id = :teamId AND pt.isActive = true AND p.deleted = false")
    List<com.athleticaos.backend.entities.Player> findPlayersByTeamId(@Param("teamId") UUID teamId);

    @Query("SELECT COUNT(pt) FROM PlayerTeam pt WHERE pt.team.id = :teamId AND pt.player.deleted = false")
    long countByTeamId(@Param("teamId") UUID teamId);

    @Query("SELECT pt FROM PlayerTeam pt JOIN FETCH pt.player p JOIN FETCH pt.team t LEFT JOIN FETCH t.organisation WHERE p.id IN :playerIds AND pt.isActive = true AND p.deleted = false")
    List<PlayerTeam> findByPlayerIdInAndIsActiveTrue(@Param("playerIds") java.util.Collection<UUID> playerIds);

    @Query("SELECT pt.team.id, COUNT(pt) FROM PlayerTeam pt WHERE pt.isActive = true AND pt.player.deleted = false GROUP BY pt.team.id")
    List<Object[]> countActivePlayersGroupedByTeam();

    /** Same as countActivePlayersGroupedByTeam, restricted to the given teams (one page of the directory). */
    @Query("SELECT pt.team.id, COUNT(pt) FROM PlayerTeam pt WHERE pt.team.id IN :teamIds AND pt.isActive = true AND pt.player.deleted = false GROUP BY pt.team.id")
    List<Object[]> countActivePlayersGroupedByTeamIds(@Param("teamIds") java.util.Collection<UUID> teamIds);

    /** Raw positions of active memberships of non-deleted players, for the public filter dropdown. */
    @Query("SELECT DISTINCT pt.position FROM PlayerTeam pt WHERE pt.isActive = true AND pt.player.deleted = false AND pt.position IS NOT NULL")
    List<String> findDistinctActivePositions();

    @Query("SELECT CASE WHEN COUNT(pt) > 0 THEN true ELSE false END FROM PlayerTeam pt WHERE pt.player.id = :playerId AND pt.isActive = true AND pt.team.organisation.id IN :orgIds")
    boolean existsActiveByPlayerIdAndOrganisationIdIn(@Param("playerId") UUID playerId, @Param("orgIds") java.util.Collection<UUID> orgIds);
}
