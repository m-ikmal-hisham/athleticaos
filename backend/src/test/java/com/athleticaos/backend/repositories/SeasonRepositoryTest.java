package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Season;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@ActiveProfiles("test")
class SeasonRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private SeasonRepository seasonRepository;

    private Organisation org(String name, String slug) {
        Organisation org = Organisation.builder().name(name).slug(slug).orgType("CLUB").build();
        return entityManager.persist(org);
    }

    private Season season(String name, String code, Organisation organiser, boolean deleted, LocalDateTime createdAt) {
        Season s = entityManager.persist(Season.builder().name(name).code(code).organiser(organiser).deleted(deleted).build());
        entityManager.flush();
        // created_at is not updatable through the entity, so pin it with SQL for a stable order
        entityManager.getEntityManager()
                .createNativeQuery("UPDATE season SET created_at = ?1 WHERE id = ?2")
                .setParameter(1, createdAt)
                .setParameter(2, s.getId())
                .executeUpdate();
        return s;
    }

    @Test
    void findActive_matchesSameOrganiserIgnoringCaseAndSpaces_oldestFirst() {
        Organisation orgA = org("Org A", "org-a");
        Season newer = season("2026", "2026-newer", orgA, false, LocalDateTime.of(2026, 3, 1, 0, 0));
        Season older = season(" 2026 ", "2026-older", orgA, false, LocalDateTime.of(2026, 1, 1, 0, 0));
        entityManager.clear();

        List<Season> result = seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(orgA.getId(), "2026");

        assertThat(result).extracting(Season::getId).containsExactly(older.getId(), newer.getId());
    }

    @Test
    void findActive_skipsDeletedSeasonWithSameName() {
        Organisation orgA = org("Org A", "org-a");
        season("2026", "2026", orgA, true, LocalDateTime.of(2026, 1, 1, 0, 0));
        entityManager.clear();

        assertThat(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(orgA.getId(), "2026")).isEmpty();
    }

    @Test
    void findActive_ignoresSeasonsWithoutOrganiser() {
        Organisation orgA = org("Org A", "org-a");
        season("2026", "2026", null, false, LocalDateTime.of(2026, 1, 1, 0, 0));
        entityManager.clear();

        assertThat(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(orgA.getId(), "2026")).isEmpty();
    }

    @Test
    void findActive_keepsOtherOrganisersSeparate() {
        Organisation orgA = org("Org A", "org-a");
        Organisation orgB = org("Org B", "org-b");
        Season seasonB = season("2026", "2026", orgB, false, LocalDateTime.of(2026, 1, 1, 0, 0));
        entityManager.clear();

        assertThat(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(orgA.getId(), "2026")).isEmpty();
        assertThat(seasonRepository.findActiveByOrganiserIdAndNameIgnoreCase(orgB.getId(), "2026"))
                .extracting(Season::getId).containsExactly(seasonB.getId());
    }

    @Test
    void existsByCode_detectsAnyExistingCode() {
        Organisation orgB = org("Org B", "org-b");
        season("2026", "2026", orgB, true, LocalDateTime.of(2026, 1, 1, 0, 0));
        entityManager.clear();

        assertThat(seasonRepository.existsByCode("2026")).isTrue();
        assertThat(seasonRepository.existsByCode("2027")).isFalse();
    }
}
