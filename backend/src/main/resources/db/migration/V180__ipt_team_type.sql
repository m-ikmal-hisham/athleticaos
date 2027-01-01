-- V180__ipt_team_type.sql
-- Adds IPT (Institusi Pengajian Tinggi) for college and university teams.
-- organisations.org_type and organisations.org_level are plain VARCHAR columns with no CHECK
-- constraint, so IPT needs no schema change there. teams.team_type has a CHECK constraint
-- (added in V179), so it is widened here. No existing rows change.

ALTER TABLE teams DROP CONSTRAINT IF EXISTS chk_teams_team_type;

ALTER TABLE teams
    ADD CONSTRAINT chk_teams_team_type
        CHECK (team_type IN ('CLUB', 'SCHOOL', 'IPT', 'STATE', 'NATIONAL', 'INVITATIONAL'));

COMMENT ON COLUMN organisations.org_level IS
    'Organisation hierarchy level: WORLD, CONTINENTAL, REGIONAL, COUNTRY, STATE, DIVISION, DISTRICT, CLUB, SCHOOL, IPT';
