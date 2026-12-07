package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.Season;
import com.athleticaos.backend.enums.SeasonLevel;
import com.athleticaos.backend.enums.SeasonStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SeasonRepository extends JpaRepository<Season, UUID> {
    List<Season> findByStatus(SeasonStatus status);

    List<Season> findByLevel(SeasonLevel level);

    List<Season> findByDeletedFalse();

    List<Season> findByStatusAndDeletedFalse(SeasonStatus status);

    /**
     * Active (not deleted) seasons of one organiser whose name matches ignoring case and
     * surrounding whitespace, oldest first. Seasons without an organiser never match.
     */
    @Query("SELECT s FROM Season s " +
            "WHERE s.organiser.id = :organiserId " +
            "AND LOWER(TRIM(s.name)) = LOWER(TRIM(:name)) " +
            "AND s.deleted = false " +
            "ORDER BY s.createdAt ASC, s.id ASC")
    List<Season> findActiveByOrganiserIdAndNameIgnoreCase(@Param("organiserId") UUID organiserId,
            @Param("name") String name);

    boolean existsByCode(String code);
}
