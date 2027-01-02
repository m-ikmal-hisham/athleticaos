package com.athleticaos.backend.controllers;

import com.athleticaos.backend.services.CspReportRateLimiter;
import com.athleticaos.backend.utils.ClientIpUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Pattern;

@Slf4j
@RestController
@RequestMapping("/api/public/csp-report")
public class PublicCspReportController {

    static final int MAX_BODY_BYTES = 16 * 1024;
    private static final int MAX_FIELD_LENGTH = 200;
    private static final Pattern CONTROL_CHARS = Pattern.compile("[\\p{Cc}\\u2028\\u2029]");
    private static final Set<String> BLOCKED_KEYWORDS = Set.of("inline", "eval", "data", "blob");

    private final CspReportRateLimiter rateLimiter;
    private final ObjectMapper objectMapper;

    public PublicCspReportController(CspReportRateLimiter rateLimiter, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.objectMapper = objectMapper;
    }

    @PostMapping(consumes = MediaType.ALL_VALUE)
    public ResponseEntity<Void> receiveReport(HttpServletRequest request) {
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

        String clientIp = ClientIpUtils.getClientIp(request);
        if (rateLimiter.isRateLimited(clientIp)) {
            return ResponseEntity.noContent().build();
        }

        String body = new String(rawBytes, StandardCharsets.UTF_8);
        if (body.isBlank()) {
            return ResponseEntity.noContent().build();
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(body);
        } catch (JacksonException e) {
            return ResponseEntity.noContent().build();
        }

        if (root == null) {
            return ResponseEntity.noContent().build();
        }

        if (root.isObject()) {
            JsonNode cspReport = root.get("csp-report");
            if (cspReport != null && cspReport.isObject()) {
                if (rateLimiter.tryAcquire(clientIp)) {
                    logViolation(
                            firstNonBlank(text(cspReport, "effective-directive"), text(cspReport, "violated-directive")),
                            text(cspReport, "blocked-uri"),
                            text(cspReport, "document-uri"),
                            text(cspReport, "source-file"),
                            numberText(cspReport, "line-number"),
                            text(cspReport, "disposition")
                    );
                }
            }
        } else if (root.isArray()) {
            for (JsonNode item : root) {
                if (!item.isObject()) {
                    continue;
                }
                if (!"csp-violation".equals(text(item, "type"))) {
                    continue;
                }
                JsonNode reportBody = item.get("body");
                if (reportBody == null || !reportBody.isObject()) {
                    continue;
                }
                if (!rateLimiter.tryAcquire(clientIp)) {
                    break;
                }
                logViolation(
                        firstNonBlank(text(reportBody, "effectiveDirective"), text(reportBody, "violatedDirective")),
                        firstNonBlank(text(reportBody, "blockedURL"), text(reportBody, "blocked-uri")),
                        firstNonBlank(text(reportBody, "documentURL"), text(item, "url"), text(reportBody, "document-uri")),
                        firstNonBlank(text(reportBody, "sourceFile"), text(reportBody, "source-file")),
                        firstNonBlank(numberText(reportBody, "lineNumber"), numberText(reportBody, "line-number")),
                        text(reportBody, "disposition")
                );
            }
        }

        return ResponseEntity.noContent().build();
    }

    /**
     * Reads at most MAX_BODY_BYTES from the stream. Returns null if the body exceeds the limit.
     */
    private static byte[] readBoundedBody(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > MAX_BODY_BYTES) {
                return null;
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    private void logViolation(
            String rawDirective,
            String rawBlockedUri,
            String rawDocumentUri,
            String rawSourceFile,
            String rawLineNumber,
            String rawDisposition) {
        String directive = sanitizeField(rawDirective);
        String blocked = reduceBlockedUri(rawBlockedUri);
        String document = reduceDocumentUri(rawDocumentUri);
        String source = reduceSourceFile(rawSourceFile);
        String line = sanitizeField(rawLineNumber);
        String disposition = sanitizeField(rawDisposition);

        log.warn("CSP report: directive={} blocked={} document={} source={} line={} disposition={}",
                directive, blocked, document, source, line, disposition);
    }

    private static String reduceBlockedUri(String raw) {
        String cleaned = stripControlAndTrim(raw);
        if (cleaned.isEmpty()) {
            return "-";
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        if (BLOCKED_KEYWORDS.contains(lower)) {
            return lower;
        }
        if (lower.startsWith("data:")) {
            return "data";
        }
        if (lower.startsWith("blob:")) {
            return "blob";
        }
        try {
            URI uri = URI.create(cleaned);
            if (uri.getScheme() != null && uri.getHost() != null) {
                return cap(uri.getScheme() + "://" + uri.getHost());
            }
            if (uri.getScheme() != null) {
                return cap(uri.getScheme());
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to manual reduction
        }
        int schemeIdx = cleaned.indexOf("://");
        if (schemeIdx > 0) {
            String withoutQuery = stripQueryAndFragment(cleaned);
            int pathStart = withoutQuery.indexOf('/', schemeIdx + 3);
            String origin = pathStart >= 0 ? withoutQuery.substring(0, pathStart) : withoutQuery;
            return cap(origin);
        }
        return "-";
    }

    private static String reduceDocumentUri(String raw) {
        String cleaned = stripControlAndTrim(raw);
        if (cleaned.isEmpty()) {
            return "-";
        }
        try {
            URI uri = URI.create(cleaned);
            String path = uri.getPath();
            if (path != null) {
                return cap(path.isEmpty() ? "/" : path);
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to manual reduction
        }
        String withoutQuery = stripQueryAndFragment(cleaned);
        int schemeIdx = withoutQuery.indexOf("://");
        if (schemeIdx >= 0) {
            int pathStart = withoutQuery.indexOf('/', schemeIdx + 3);
            return cap(pathStart >= 0 ? withoutQuery.substring(pathStart) : "/");
        }
        return cap(withoutQuery);
    }

    private static String reduceSourceFile(String raw) {
        String cleaned = stripControlAndTrim(raw);
        if (cleaned.isEmpty()) {
            return "-";
        }
        try {
            URI uri = URI.create(cleaned);
            if (uri.getScheme() != null && uri.getHost() != null) {
                String path = uri.getPath() != null ? uri.getPath() : "";
                return cap(uri.getScheme() + "://" + uri.getHost() + path);
            }
            if (uri.getScheme() != null) {
                return cap(uri.getScheme());
            }
        } catch (IllegalArgumentException ignored) {
            // Fall through to manual reduction
        }
        return cap(stripQueryAndFragment(cleaned));
    }

    private static String stripQueryAndFragment(String value) {
        int end = value.length();
        int q = value.indexOf('?');
        if (q >= 0 && q < end) {
            end = q;
        }
        int hash = value.indexOf('#');
        if (hash >= 0 && hash < end) {
            end = hash;
        }
        return value.substring(0, end);
    }

    private static String sanitizeField(String raw) {
        String cleaned = stripControlAndTrim(raw);
        return cleaned.isEmpty() ? "-" : cap(cleaned);
    }

    private static String stripControlAndTrim(String raw) {
        if (raw == null) {
            return "";
        }
        return CONTROL_CHARS.matcher(raw).replaceAll("").trim();
    }

    private static String cap(String value) {
        return value.length() > MAX_FIELD_LENGTH ? value.substring(0, MAX_FIELD_LENGTH) : value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull() || !value.isValueNode()) {
            return null;
        }
        return value.asString();
    }

    private static String numberText(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            OptionalLong number = value.asLongOpt();
            return number.isPresent() ? String.valueOf(number.getAsLong()) : null;
        }
        if (value.isString()) {
            return value.asString();
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
