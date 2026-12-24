package com.athleticaos.backend.repositories;

import com.athleticaos.backend.entities.Match;
import com.athleticaos.backend.entities.MatchEvent;
import com.athleticaos.backend.entities.Organisation;
import com.athleticaos.backend.entities.Person;
import com.athleticaos.backend.entities.Player;
import com.athleticaos.backend.entities.Team;
import com.athleticaos.backend.entities.Tournament;
import com.athleticaos.backend.enums.MatchEventType;
import com.athleticaos.backend.enums.MatchStatus;
import com.athleticaos.backend.enums.TournamentStatus;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@ActiveProfiles("test")
class MatchEventRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private MatchEventRepository matchEventRepository;

    @Test
    @DisplayName("findByMatchId eagerly fetches relatedPlayer and its person in a single query and keeps events without relatedPlayer")
    void findByMatchId_fetchesRelatedPlayerAndPersonInSingleQuery() {
        Organisation org = entityManager.persist(Organisation.builder()
                .name("Test Org")
                .slug("test-org-events")
                .orgType("CLUB")
                .build());

        Team homeTeam = entityManager.persist(Team.builder()
                .name("Home XV")
                .shortName("HXV")
                .slug("home-xv-events")
                .organisation(org)
                .category("SENIOR")
                .ageGroup("OPEN")
                .status("Active")
                .build());

        Team awayTeam = entityManager.persist(Team.builder()
                .name("Away XV")
                .shortName("AXV")
                .slug("away-xv-events")
                .organisation(org)
                .category("SENIOR")
                .ageGroup("OPEN")
                .status("Active")
                .build());

        Person outPerson = entityManager.persist(Person.builder()
                .firstName("Ali")
                .lastName("Ahmad")
                .email("ali.sub@example.test")
                .dob(LocalDate.of(1999, 1, 1))
                .gender("MALE")
                .nationality("MALAYSIAN")
                .build());
        Player outPlayer = entityManager.persist(Player.builder()
                .person(outPerson)
                .slug("ali-sub")
                .status("ACTIVE")
                .deleted(false)
                .build());

        Person inPerson = entityManager.persist(Person.builder()
                .firstName("Bala")
                .lastName("Subra")
                .email("bala.sub@example.test")
                .dob(LocalDate.of(2000, 2, 2))
                .gender("MALE")
                .nationality("MALAYSIAN")
                .build());
        Player inPlayer = entityManager.persist(Player.builder()
                .person(inPerson)
                .slug("bala-sub")
                .status("ACTIVE")
                .deleted(false)
                .build());

        Tournament tournament = entityManager.persist(Tournament.builder()
                .name("Test Cup")
                .slug("test-cup-events")
                .organiserOrg(org)
                .startDate(LocalDate.now())
                .endDate(LocalDate.now().plusDays(2))
                .venue("Main Field")
                .level("NATIONAL")
                .isPublished(true)
                .status(TournamentStatus.PUBLISHED)
                .deleted(false)
                .build());

        Match match = entityManager.persist(Match.builder()
                .tournament(tournament)
                .homeTeam(homeTeam)
                .awayTeam(awayTeam)
                .matchCode("M-EV-01")
                .matchDate(LocalDate.now())
                .kickOffTime(LocalTime.of(15, 0))
                .status(MatchStatus.COMPLETED)
                .deleted(false)
                .build());

        entityManager.persist(MatchEvent.builder()
                .match(match)
                .team(homeTeam)
                .player(outPlayer)
                .relatedPlayer(inPlayer)
                .eventType(MatchEventType.SUBSTITUTION)
                .minute(50)
                .build());

        entityManager.persist(MatchEvent.builder()
                .match(match)
                .team(homeTeam)
                .player(outPlayer)
                .eventType(MatchEventType.TRY)
                .minute(12)
                .build());

        entityManager.flush();
        entityManager.clear();

        SessionFactory sessionFactory = entityManager.getEntityManager()
                .getEntityManagerFactory()
                .unwrap(SessionFactory.class);
        Statistics stats = sessionFactory.getStatistics();
        stats.setStatisticsEnabled(true);
        stats.clear();

        List<MatchEvent> loaded = matchEventRepository.findByMatchId(match.getId());

        assertThat(stats.getPrepareStatementCount()).isEqualTo(1L);
        assertThat(loaded).hasSize(2);

        MatchEvent sub = loaded.stream()
                .filter(e -> e.getEventType() == MatchEventType.SUBSTITUTION)
                .findFirst()
                .orElseThrow();
        MatchEvent tryEvent = loaded.stream()
                .filter(e -> e.getEventType() == MatchEventType.TRY)
                .findFirst()
                .orElseThrow();

        assertThat(Hibernate.isInitialized(sub.getTeam())).isTrue();
        assertThat(Hibernate.isInitialized(sub.getPlayer())).isTrue();
        assertThat(Hibernate.isInitialized(sub.getPlayer().getPerson())).isTrue();
        assertThat(Hibernate.isInitialized(sub.getRelatedPlayer())).isTrue();
        assertThat(Hibernate.isInitialized(sub.getRelatedPlayer().getPerson())).isTrue();
        assertThat(tryEvent.getRelatedPlayer()).isNull();

        // Detach everything (simulates spring.jpa.open-in-view=false outside transaction)
        entityManager.clear();

        assertThat(sub.getRelatedPlayer().getPerson().getFirstName()).isEqualTo("Bala");
        assertThat(sub.getRelatedPlayer().getPerson().getLastName()).isEqualTo("Subra");
        assertThat(stats.getPrepareStatementCount()).isEqualTo(1L);
    }
}
