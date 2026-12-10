package com.athleticaos.backend.controllers;

import com.athleticaos.backend.config.VisitorAnalyticsProperties;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsBuffer;
import com.athleticaos.backend.services.analytics.VisitorAnalyticsRateLimiter;
import com.athleticaos.backend.services.analytics.VisitorBotFilter;
import com.athleticaos.backend.services.analytics.VisitorKeyService;
import com.athleticaos.backend.services.analytics.VisitorPageViewEvent;
import com.athleticaos.backend.utils.ClientIpUtils;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Cookie-less public page-view ingestion endpoint.
 * <p>
 * Security & privacy guarantees:
 * - Hard 2 KB body cap (413 Payload Too Large above).
 * - Always returns 204 No Content for valid or ignored requests (never leaks why an event was ignored).
 * - Honours {@code Sec-GPC: 1}, {@code DNT: 1}, bot filtering, and per-IP rate limiting.
 * - Never logs request bodies, client IP addresses, user agents, or visitor keys.
 */
@RestController
@RequestMapping("/api/public/analytics")
public class PublicVisitorAnalyticsController {

    static final int MAX_BODY_BYTES = 2 * 1024;
    private static final int MAX_ENTITY_REF_LENGTH = 160;
    private static final int MAX_ROUTE_TEMPLATE_LENGTH = 120;
    private static final int MAX_REFERRER_HOST_LENGTH = 253;

    static final Set<String> ALLOWED_PAGE_TYPES = Set.of(
            "home",
            "tournaments",
            "tournament_detail",
            "match_center",
            "media_match",
            "teams",
            "team_detail",
            "players",
            "player_detail",
            "organisations",
            "organisation_detail",
            "certificate_verify",
            "how_it_works",
            "journey",
            "partners",
            "contact",
            "privacy",
            "terms",
            "data_requests"
    );

    static final Set<String> ALLOWED_ENTITY_TYPES = Set.of(
            "tournament",
            "team",
            "player",
            "organisation",
            "match"
    );

    static final Set<String> ALLOWED_LANGS = Set.of("en", "ms");
    static final Set<String> ALLOWED_DEVICES = Set.of("phone", "tablet", "desktop");

    private static final Pattern ENTITY_REF_PATTERN = Pattern.compile("^[A-Za-z0-9._-]{1,160}$");
    private static final Pattern ROUTE_TEMPLATE_PATTERN = Pattern.compile("^/[A-Za-z0-9/_:-]{0,119}$");
    private static final Pattern BARE_HOST_PATTERN = Pattern.compile(
            "^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+$"
    );
    private static final Pattern COUNTRY_PATTERN = Pattern.compile("^[A-Z]{2}$");

    private final VisitorAnalyticsProperties properties;
    private final VisitorAnalyticsRateLimiter rateLimiter;
    private final VisitorBotFilter botFilter;
    private final VisitorKeyService visitorKeyService;
    private final VisitorAnalyticsBuffer buffer;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Autowired
    public PublicVisitorAnalyticsController(
            VisitorAnalyticsProperties properties,
            VisitorAnalyticsRateLimiter rateLimiter,
            VisitorBotFilter botFilter,
            VisitorKeyService visitorKeyService,
            VisitorAnalyticsBuffer buffer,
            ObjectMapper objectMapper) {
        this(properties, rateLimiter, botFilter, visitorKeyService, buffer, objectMapper, Clock.systemUTC());
    }

    PublicVisitorAnalyticsController(
            VisitorAnalyticsProperties properties,
            VisitorAnalyticsRateLimiter rateLimiter,
            VisitorBotFilter botFilter,
            VisitorKeyService visitorKeyService,
            VisitorAnalyticsBuffer buffer,
            ObjectMapper objectMapper,
            Clock clock) {
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.botFilter = botFilter;
        this.visitorKeyService = visitorKeyService;
        this.buffer = buffer;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @PostMapping(value = "/pv", consumes = MediaType.ALL_VALUE)
    public ResponseEntity<Void> recordPageView(HttpServletRequest request) {
        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        byte[] rawBytes;
        try {
            rawBytes = readBoundedBody(request.getInputStream());
        } catch (IOException e) {
            return ResponseEntity.noContent().build();
        }

        if (rawBytes == null) {
            return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).build();
        }

        if (!properties.isEnabled()) {
            return ResponseEntity.noContent().build();
        }

        if (isPrivacyOptOut(request)) {
            return ResponseEntity.noContent().build();
        }

        String userAgent = request.getHeader(HttpHeaders.USER_AGENT);
        if (botFilter.isBot(userAgent)) {
            return ResponseEntity.noContent().build();
        }

        String clientIp = ClientIpUtils.getClientIp(request);
        if (!rateLimiter.tryAcquire(clientIp)) {
            return ResponseEntity.noContent().build();
        }

        String body = new String(rawBytes, StandardCharsets.UTF_8);
        if (body.isBlank()) {
            return ResponseEntity.noContent().build();
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            return ResponseEntity.noContent().build();
        }

        if (root == null || !root.isObject()) {
            return ResponseEntity.noContent().build();
        }

        String pageType = optionalTrimmedText(root, "pageType");
        if (pageType == null || !ALLOWED_PAGE_TYPES.contains(pageType)) {
            return ResponseEntity.noContent().build();
        }

        String entityType = optionalTrimmedText(root, "entityType");
        String entityRef = optionalTrimmedText(root, "entityRef");
        if (entityType != null) {
            if (!ALLOWED_ENTITY_TYPES.contains(entityType)) {
                return ResponseEntity.noContent().build();
            }
            if (entityRef == null
                    || entityRef.length() > MAX_ENTITY_REF_LENGTH
                    || !ENTITY_REF_PATTERN.matcher(entityRef).matches()) {
                return ResponseEntity.noContent().build();
            }
        } else if (entityRef != null) {
            return ResponseEntity.noContent().build();
        }

        String routeTemplate = optionalTrimmedText(root, "routeTemplate");
        if (routeTemplate == null
                || routeTemplate.length() > MAX_ROUTE_TEMPLATE_LENGTH
                || !ROUTE_TEMPLATE_PATTERN.matcher(routeTemplate).matches()) {
            return ResponseEntity.noContent().build();
        }

        String lang = optionalTrimmedText(root, "lang");
        if (lang == null || !ALLOWED_LANGS.contains(lang)) {
            return ResponseEntity.noContent().build();
        }

        String device = optionalTrimmedText(root, "device");
        if (device == null || !ALLOWED_DEVICES.contains(device)) {
            return ResponseEntity.noContent().build();
        }

        String rawReferrer = optionalTrimmedText(root, "referrerHost");
        String referrerHost = null;
        if (rawReferrer != null) {
            String normalizedHost = rawReferrer.toLowerCase(Locale.ROOT);
            if (normalizedHost.length() > MAX_REFERRER_HOST_LENGTH
                    || !BARE_HOST_PATTERN.matcher(normalizedHost).matches()) {
                return ResponseEntity.noContent().build();
            }
            if (!properties.isOwnHost(normalizedHost)) {
                referrerHost = normalizedHost;
            }
        }

        String country = parseCountryHeader(request.getHeader("CloudFront-Viewer-Country"));
        String visitorDayKey = visitorKeyService.computeDailyKey(clientIp, userAgent);

        VisitorPageViewEvent event = new VisitorPageViewEvent(
                clock.instant(),
                pageType,
                entityType,
                entityRef,
                routeTemplate,
                lang,
                device,
                referrerHost,
                country,
                visitorDayKey
        );
        buffer.offer(event);

        return ResponseEntity.noContent().build();
    }

    private static boolean isPrivacyOptOut(HttpServletRequest request) {
        String gpc = request.getHeader("Sec-GPC");
        if (gpc != null && "1".equals(gpc.trim())) {
            return true;
        }
        String dnt = request.getHeader("DNT");
        return dnt != null && "1".equals(dnt.trim());
    }

    private static String parseCountryHeader(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return COUNTRY_PATTERN.matcher(trimmed).matches() ? trimmed : null;
    }

    private static String optionalTrimmedText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (!value.isTextual()) {
            return "";
        }
        String trimmed = value.asText().trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static byte[] readBoundedBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int total = 0;
        int read;
        while ((read = in.read(buf)) != -1) {
            total += read;
            if (total > MAX_BODY_BYTES) {
                return null;
            }
            out.write(buf, 0, read);
        }
        return out.toByteArray();
    }
}
