package com.athleticaos.backend.controllers;

import com.athleticaos.backend.services.ImageDerivativeService;
import com.athleticaos.backend.services.PublicLogoClassificationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * Dedicated public image derivative endpoint for verified public organisation, team, and
 * tournament logos.
 *
 * <p>Permission classification runs before any filesystem access or 304 short-circuit.
 * Every error path explicitly emits {@code Cache-Control: no-store}.
 */
@RestController
@RequestMapping("/api/public/images")
@RequiredArgsConstructor
public class PublicImageController {

    private final PublicLogoClassificationService classificationService;
    private final ImageDerivativeService derivativeService;

    @Value("${app.images.cache-control:public, max-age=86400, must-revalidate}")
    private String cacheControlHeader;

    @RequestMapping(value = "/logos/{assetId}", method = {RequestMethod.GET, RequestMethod.HEAD})
    public ResponseEntity<Resource> servePublicLogo(
            @PathVariable String assetId,
            @RequestParam(name = "w", required = false, defaultValue = "160") Integer width,
            @RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch,
            HttpServletRequest request) {

        if (!ImageDerivativeService.isAllowedWidth(width)) {
            return noStoreError(HttpStatus.BAD_REQUEST);
        }

        // Permission classification + current-logo hash check ALWAYS precedes disk read & 304.
        Optional<PublicLogoClassificationService.ClassifiedLogo> classifiedOpt =
                classificationService.resolveAuthorizedLogo(assetId);
        if (classifiedOpt.isEmpty()) {
            return noStoreError(HttpStatus.NOT_FOUND);
        }

        PublicLogoClassificationService.ClassifiedLogo classified = classifiedOpt.get();
        ImageDerivativeService.DerivativeResult derivative;
        try {
            derivative = derivativeService.getOrCreateDerivative(
                    classified.canonicalFilename(),
                    classified.resolvedFile(),
                    width);
        } catch (ImageDerivativeService.UnsupportedImageFormatException ex) {
            return noStoreError(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        } catch (ImageDerivativeService.ImageValidationException ex) {
            return noStoreError(HttpStatus.NOT_FOUND);
        } catch (ImageDerivativeService.ImageTransformBusyException ex) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .header(HttpHeaders.RETRY_AFTER, "2")
                    .build();
        }

        if (etagMatches(ifNoneMatch, derivative.etag())) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .header(HttpHeaders.ETAG, derivative.etag())
                    .header(HttpHeaders.CACHE_CONTROL, cacheControlHeader)
                    .header("X-Content-Type-Options", "nosniff")
                    .build();
        }

        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(derivative.contentType()))
                .contentLength(derivative.contentLength())
                .header(HttpHeaders.ETAG, derivative.etag())
                .header(HttpHeaders.CACHE_CONTROL, cacheControlHeader)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline");

        if (HttpMethod.HEAD.matches(request.getMethod())) {
            return builder.build();
        }

        return builder.body(new FileSystemResource(derivative.cachedFile()));
    }

    private static ResponseEntity<Resource> noStoreError(HttpStatus status) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .build();
    }

    /**
     * Weak comparison per RFC 9110 §13.1.2 for If-None-Match (handles "*", single ETag,
     * weak ETag W/"...", and comma-separated lists).
     */
    static boolean etagMatches(String ifNoneMatchHeader, String currentEtag) {
        if (ifNoneMatchHeader == null || ifNoneMatchHeader.isBlank() || currentEtag == null) {
            return false;
        }
        String trimmedHeader = ifNoneMatchHeader.trim();
        if ("*".equals(trimmedHeader)) {
            return true;
        }
        String normalizedCurrent = stripWeakPrefix(currentEtag.trim());
        for (String part : trimmedHeader.split(",")) {
            String candidate = stripWeakPrefix(part.trim());
            if (!candidate.isEmpty() && candidate.equals(normalizedCurrent)) {
                return true;
            }
        }
        return false;
    }

    private static String stripWeakPrefix(String etag) {
        if (etag.startsWith("W/") || etag.startsWith("w/")) {
            return etag.substring(2).trim();
        }
        return etag;
    }
}
