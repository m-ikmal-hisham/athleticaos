package com.athleticaos.backend.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
public class FileStorageService {

    private final Path fileStorageLocation;

    public FileStorageService() {
        this("uploads");
    }

    @Autowired
    public FileStorageService(@Value("${app.uploads.dir:uploads}") String uploadsDir) {
        this.fileStorageLocation = Paths.get(uploadsDir).toAbsolutePath().normalize();

        try {
            Files.createDirectories(this.fileStorageLocation);
        } catch (Exception ex) {
            throw new RuntimeException("Could not create the directory where the uploaded files will be stored.", ex);
        }
    }

    public Path getStorageRoot() {
        return this.fileStorageLocation;
    }

    public String storeFile(MultipartFile file) {
        String originalFileName = file.getOriginalFilename();
        if (originalFileName == null || originalFileName.isBlank()) {
            throw new RuntimeException("Sorry! Filename is empty");
        }
        String cleanFileName = StringUtils.cleanPath(originalFileName);
        // Strip any path segments so stored files always live directly inside the uploads root
        int lastSlash = Math.max(cleanFileName.lastIndexOf('/'), cleanFileName.lastIndexOf('\\'));
        if (lastSlash >= 0) {
            cleanFileName = cleanFileName.substring(lastSlash + 1);
        }
        if (cleanFileName.isBlank() || cleanFileName.contains("..") || cleanFileName.indexOf('\0') >= 0) {
            throw new RuntimeException("Sorry! Filename contains invalid path sequence " + cleanFileName);
        }
        while (cleanFileName.startsWith(".")) {
            cleanFileName = cleanFileName.substring(1);
        }
        if (cleanFileName.isBlank()) {
            cleanFileName = "upload";
        }

        String fileName = UUID.randomUUID() + "_" + cleanFileName;

        try {
            Path targetLocation = this.fileStorageLocation.resolve(fileName).normalize();
            if (!targetLocation.startsWith(this.fileStorageLocation)) {
                throw new RuntimeException("Sorry! Filename escapes storage root");
            }
            Files.copy(file.getInputStream(), targetLocation, StandardCopyOption.REPLACE_EXISTING);
            return "/api/v1/uploads/" + fileName;
        } catch (IOException ex) {
            throw new RuntimeException("Could not store file " + fileName + ". Please try again!", ex);
        }
    }

    /**
     * Validates that a filename is a single safe regular file name (no subdirectories,
     * path traversal, null bytes, or leading dot).
     */
    public static boolean isSafeFlatFilename(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        if (fileName.startsWith(".") || fileName.contains("..")
                || fileName.contains("/") || fileName.contains("\\")
                || fileName.indexOf('\0') >= 0) {
            return false;
        }
        return true;
    }

    /**
     * Resolves a single flat filename within the uploads root, verifying both lexical
     * containment and symlink-resolved real-path containment, and requiring a regular file.
     */
    public Optional<Path> resolveContainedUploadFile(String fileName) {
        if (!isSafeFlatFilename(fileName)) {
            return Optional.empty();
        }
        try {
            Path candidate = this.fileStorageLocation.resolve(fileName).normalize();
            if (!candidate.startsWith(this.fileStorageLocation) || !Files.exists(candidate)) {
                return Optional.empty();
            }
            Path realRoot = this.fileStorageLocation.toRealPath();
            Path realFile = candidate.toRealPath();
            if (!realFile.startsWith(realRoot) || !Files.isRegularFile(realFile)) {
                return Optional.empty();
            }
            return Optional.of(realFile);
        } catch (IOException ex) {
            return Optional.empty();
        }
    }

    /**
     * Extracts a safe canonical local upload filename from a relative upload path
     * ({@code /api/v1/uploads/...} or {@code /uploads/...}) or from an absolute URL whose
     * scheme+host+port matches one of the explicitly configured own API origins.
     * Foreign hosts, protocol-relative URLs, and non-upload paths return empty.
     */
    public static Optional<String> extractLocalUploadFilename(String url, Collection<String> allowedOwnOrigins) {
        if (url == null || url.isBlank()) {
            return Optional.empty();
        }
        String trimmed = url.trim();
        // Reject protocol-relative URLs (e.g. //evil.example/api/v1/uploads/a.png)
        if (trimmed.startsWith("//")) {
            return Optional.empty();
        }

        String path;
        if (trimmed.startsWith("/")) {
            path = stripQueryAndFragment(trimmed);
        } else if (trimmed.regionMatches(true, 0, "http://", 0, 7)
                || trimmed.regionMatches(true, 0, "https://", 0, 8)) {
            if (allowedOwnOrigins == null || allowedOwnOrigins.isEmpty()) {
                return Optional.empty();
            }
            URI uri;
            try {
                uri = URI.create(trimmed);
            } catch (IllegalArgumentException ex) {
                return Optional.empty();
            }
            String normalizedOrigin = normalizeOrigin(uri);
            if (normalizedOrigin == null) {
                return Optional.empty();
            }
            boolean matched = false;
            for (String allowed : allowedOwnOrigins) {
                if (allowed == null || allowed.isBlank()) {
                    continue;
                }
                try {
                    String allowedNorm = normalizeOrigin(URI.create(allowed.trim()));
                    if (normalizedOrigin.equals(allowedNorm)) {
                        matched = true;
                        break;
                    }
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed configured origin entries
                }
            }
            if (!matched) {
                return Optional.empty();
            }
            path = uri.getRawPath();
            if (path == null) {
                return Optional.empty();
            }
        } else {
            return Optional.empty();
        }

        String fileName;
        if (path.startsWith("/api/v1/uploads/")) {
            fileName = path.substring("/api/v1/uploads/".length());
        } else if (path.startsWith("/uploads/")) {
            fileName = path.substring("/uploads/".length());
        } else {
            return Optional.empty();
        }

        return isSafeFlatFilename(fileName) ? Optional.of(fileName) : Optional.empty();
    }

    private static String stripQueryAndFragment(String raw) {
        int q = raw.indexOf('?');
        int h = raw.indexOf('#');
        int cut = -1;
        if (q >= 0 && h >= 0) {
            cut = Math.min(q, h);
        } else if (q >= 0) {
            cut = q;
        } else if (h >= 0) {
            cut = h;
        }
        return cut >= 0 ? raw.substring(0, cut) : raw;
    }

    private static String normalizeOrigin(URI uri) {
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null) {
            return null;
        }
        String lowerScheme = scheme.toLowerCase(Locale.ROOT);
        if (!"http".equals(lowerScheme) && !"https".equals(lowerScheme)) {
            return null;
        }
        int port = uri.getPort();
        if (port == -1) {
            port = "https".equals(lowerScheme) ? 443 : 80;
        }
        return lowerScheme + "://" + host.toLowerCase(Locale.ROOT) + ":" + port;
    }

    @SuppressWarnings("null")
    public Resource loadFileAsResource(String fileName) {
        Path resolved = resolveContainedUploadFile(fileName)
                .orElseThrow(() -> new jakarta.persistence.EntityNotFoundException("File not found " + fileName));
        try {
            Resource resource = new UrlResource(resolved.toUri());
            if (resource.exists() && resource.isReadable()) {
                return resource;
            }
            throw new jakarta.persistence.EntityNotFoundException("File not found " + fileName);
        } catch (MalformedURLException ex) {
            throw new jakarta.persistence.EntityNotFoundException("File not found " + fileName);
        }
    }

    /**
     * Reads raw bytes for a locally uploaded asset URL (e.g. "/api/v1/uploads/uuid_logo.png"
     * or "/uploads/uuid_logo.png"). Returns null if the URL is not a local upload, escapes
     * the storage root, or does not exist on disk.
     */
    public byte[] loadUploadedBytesByUrl(String url) {
        Optional<String> fileName = extractLocalUploadFilename(url, java.util.List.of());
        if (fileName.isEmpty()) {
            return null;
        }
        Optional<Path> resolved = resolveContainedUploadFile(fileName.get());
        if (resolved.isEmpty()) {
            return null;
        }
        try {
            return Files.readAllBytes(resolved.get());
        } catch (IOException ex) {
            return null;
        }
    }
}
