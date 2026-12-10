-- V178__visitor_analytics.sql
-- Cookie-less public visitor analytics: raw page-view events (retained 90 days)
-- and nightly rolled-up daily aggregates (retained long-term).

CREATE TABLE visitor_page_views (
    id BIGSERIAL PRIMARY KEY,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    page_type VARCHAR(32) NOT NULL,
    entity_type VARCHAR(24),
    entity_ref VARCHAR(160),
    route_template VARCHAR(120) NOT NULL,
    lang VARCHAR(5) NOT NULL,
    device VARCHAR(10) NOT NULL,
    referrer_host VARCHAR(253),
    country CHAR(2),
    visitor_day_key CHAR(64) NOT NULL
);

CREATE INDEX idx_visitor_page_views_occurred_at
    ON visitor_page_views (occurred_at);

CREATE INDEX idx_visitor_page_views_entity_occurred
    ON visitor_page_views (entity_type, entity_ref, occurred_at);

CREATE TABLE visitor_daily_stats (
    id BIGSERIAL PRIMARY KEY,
    day DATE NOT NULL,
    page_type VARCHAR(32) NOT NULL,
    entity_type VARCHAR(24),
    entity_ref VARCHAR(160),
    entity_id UUID,
    lang VARCHAR(5) NOT NULL,
    device VARCHAR(10) NOT NULL,
    referrer_host VARCHAR(253),
    country CHAR(2),
    views INTEGER NOT NULL,
    unique_visitors INTEGER NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_visitor_daily_stats_dims UNIQUE NULLS NOT DISTINCT (
        day, page_type, entity_type, entity_ref, lang, device, referrer_host, country
    )
);

CREATE INDEX idx_visitor_daily_stats_day
    ON visitor_daily_stats (day);

CREATE INDEX idx_visitor_daily_stats_entity_day
    ON visitor_daily_stats (entity_type, entity_id, day)
    WHERE entity_id IS NOT NULL;
