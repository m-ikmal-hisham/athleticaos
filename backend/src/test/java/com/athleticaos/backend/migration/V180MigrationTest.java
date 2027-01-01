package com.athleticaos.backend.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Testcontainers
class V180MigrationTest {

    @Container
    @SuppressWarnings("resource")
    private static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("athleticaos_test")
            .withUsername("test")
            .withPassword("test");

    private static String jdbcUrl;
    private static String username;
    private static String password;

    private static final UUID ORG_ID = UUID.fromString("00000000-0000-4000-b000-000000000180");

    @BeforeAll
    static void setUp() throws Exception {
        postgres.start();
        jdbcUrl = postgres.getJdbcUrl();
        username = postgres.getUsername();
        password = postgres.getPassword();

        Flyway.configure().dataSource(jdbcUrl, username, password)
                .locations("classpath:db/migration").target("180").load().migrate();

        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO organisations (id, name, slug, org_type, org_level, created_at, updated_at) "
                             + "VALUES (?, ?, ?, 'IPT', 'IPT', NOW(), NOW())")) {
            ps.setObject(1, ORG_ID);
            ps.setString(2, "Universiti Contoh");
            ps.setString(3, "universiti-contoh");
            ps.executeUpdate();
        }
    }

    private static void insertTeam(String slug, String teamType) throws SQLException {
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO teams (id, organisation_id, name, slug, category, age_group, team_type) "
                             + "VALUES (?, ?, ?, ?, 'MEN', 'SENIOR', ?)")) {
            ps.setObject(1, UUID.randomUUID());
            ps.setObject(2, ORG_ID);
            ps.setString(3, slug);
            ps.setString(4, slug);
            ps.setString(5, teamType);
            ps.executeUpdate();
        }
    }

    @Test
    @DisplayName("V180 lets a team be typed IPT")
    void iptTeamTypeIsAccepted() throws Exception {
        insertTeam("uc-ipt-xv", "IPT");
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password);
             PreparedStatement ps = conn.prepareStatement("SELECT team_type FROM teams WHERE slug = 'uc-ipt-xv'")) {
            var rs = ps.executeQuery();
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo("IPT");
        }
    }

    @Test
    @DisplayName("V180 keeps rejecting unknown team types")
    void unknownTeamTypeIsRejected() {
        assertThatThrownBy(() -> insertTeam("uc-bogus", "COLLEGE"))
                .isInstanceOf(SQLException.class)
                .hasMessageContaining("chk_teams_team_type");
    }
}
