-- V179__team_type_and_country_code.sql
-- Story #185: add team_type and country_code to teams and backfill existing rows.

ALTER TABLE teams
    ADD COLUMN team_type VARCHAR(20) NOT NULL DEFAULT 'CLUB',
    ADD COLUMN country_code VARCHAR(2) NULL;

ALTER TABLE teams
    ADD CONSTRAINT chk_teams_team_type
        CHECK (team_type IN ('CLUB', 'SCHOOL', 'STATE', 'NATIONAL', 'INVITATIONAL')),
    ADD CONSTRAINT chk_teams_country_code
        CHECK (country_code IS NULL OR country_code ~ '^[A-Z]{2}$');

-- Backfill team_type = 'SCHOOL' for teams under a SCHOOL organisation; all others stay 'CLUB'.
UPDATE teams t
SET team_type = 'SCHOOL'
FROM organisations o
WHERE t.organisation_id = o.id
  AND o.org_level = 'SCHOOL';

-- Backfill country_code from the owning organisation when valid ISO 3166-1 alpha-2, else 'MY'.
UPDATE teams t
SET country_code = CASE
    WHEN o.country_code IS NOT NULL AND UPPER(TRIM(o.country_code)) ~ '^[A-Z]{2}$'
        THEN UPPER(TRIM(o.country_code))
    ELSE 'MY'
END
FROM organisations o
WHERE t.organisation_id = o.id;
