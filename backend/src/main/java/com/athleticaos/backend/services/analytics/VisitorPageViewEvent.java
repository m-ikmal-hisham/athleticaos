package com.athleticaos.backend.services.analytics;

import java.time.Instant;

/**
 * Validated, privacy-stripped public page-view event queued for batch insertion into {@code visitor_page_views}.
 * Never contains raw IP addresses, user agents, cookies, or user IDs.
 */
public record VisitorPageViewEvent(
        Instant occurredAt,
        String pageType,
        String entityType,
        String entityRef,
        String routeTemplate,
        String lang,
        String device,
        String referrerHost,
        String country,
        String visitorDayKey
) {
}
