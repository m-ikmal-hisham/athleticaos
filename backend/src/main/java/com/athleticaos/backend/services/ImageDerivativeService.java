package com.athleticaos.backend.services;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Generates and disk-caches bounded PNG/JPEG derivatives for public logos using standard
 * Java 21 ImageIO/Graphics2D.
 *
 * <p>Guarantees:
 * <ul>
 *   <li>Only fixed allow-listed bounding-box sizes ({@code 96, 160, 320}).</li>
 *   <li>Never upscales; preserves aspect ratio and alpha transparency.</li>
 *   <li>Validates magic bytes, file size, and {@link ImageReader} dimensions BEFORE full decode.</li>
 *   <li>Applies bounded EXIF Orientation (1–8) on JPEGs and strips metadata on re-encode.</li>
 *   <li>Atomic disk writes outside the static uploads root, keyed by encoder format version.</li>
 *   <li>Per-key single-flight deduplication + bounded waiting queue + concurrency semaphore.</li>
 * </ul>
 */
@Service
@Slf4j
public class ImageDerivativeService {

    public static final Set<Integer> ALLOWED_WIDTHS = Set.of(96, 160, 320);
    public static final String CACHE_FORMAT_VERSION = "v1";

    private static final float JPEG_QUALITY = 0.85f;
    private static final int MAX_APP1_BYTES = 65_536;
    private static final Pattern DERIVATIVE_FILENAME_PATTERN =
            Pattern.compile("^[0-9a-f]{64}_v[0-9]+_w(96|160|320)\\.(png|jpg)$");

    private final Path cacheDir;
    private final long maxSourceBytes;
    private final long maxLogoUploadBytes;
    private final int maxDimension;
    private final long maxPixels;
    private final int maxWaitingTransforms;
    private final long acquireTimeoutMs;

    private final Semaphore transformSemaphore;
    private final AtomicInteger waitingTransforms = new AtomicInteger(0);
    private final ConcurrentHashMap<String, CompletableFuture<DerivativeResult>> inFlight = new ConcurrentHashMap<>();

    public record CacheInventory(int derivativeCount, long totalBytes, int tempFileCount) {
    }

    public record CachePruneResult(
            boolean dryRun,
            int matchedCount,
            int deletedCount,
            long freedBytes,
            List<String> candidateFilenames) {
    }

    public record DerivativeResult(
            Path cachedFile,
            String contentType,
            long contentLength,
            String etag,
            boolean cacheHit) {
    }

    public static class UnsupportedImageFormatException extends RuntimeException {
        public UnsupportedImageFormatException(String message) {
            super(message);
        }
    }

    public static class ImageValidationException extends RuntimeException {
        public ImageValidationException(String message) {
            super(message);
        }
    }

    public static class ImageTransformBusyException extends RuntimeException {
        public ImageTransformBusyException(String message) {
            super(message);
        }
    }

    @Autowired
    public ImageDerivativeService(
            @Value("${app.images.derivative-cache-dir:image-cache}") String cacheDirPath,
            @Value("${app.images.max-source-bytes:10485760}") long maxSourceBytes,
            @Value("${app.images.max-logo-upload-bytes:5242880}") long maxLogoUploadBytes,
            @Value("${app.images.max-dimension:4096}") int maxDimension,
            @Value("${app.images.max-pixels:16000000}") long maxPixels,
            @Value("${app.images.max-concurrent-transforms:2}") int maxConcurrentTransforms,
            @Value("${app.images.max-waiting-transforms:16}") int maxWaitingTransforms,
            @Value("${app.images.transform-acquire-timeout-ms:5000}") long acquireTimeoutMs) {
        this.cacheDir = Paths.get(cacheDirPath).toAbsolutePath().normalize();
        this.maxSourceBytes = maxSourceBytes;
        this.maxLogoUploadBytes = maxLogoUploadBytes;
        this.maxDimension = maxDimension;
        this.maxPixels = maxPixels;
        this.maxWaitingTransforms = Math.max(1, maxWaitingTransforms);
        this.acquireTimeoutMs = Math.max(100, acquireTimeoutMs);
        this.transformSemaphore = new Semaphore(Math.max(1, maxConcurrentTransforms), true);

        try {
            Files.createDirectories(this.cacheDir);
        } catch (IOException ex) {
            throw new RuntimeException("Could not create image derivative cache directory: " + this.cacheDir, ex);
        }
    }

    public Path getCacheDir() {
        return cacheDir;
    }

    /** Package-private observability helper for deterministic concurrency tests. */
    int getWaitingCount() {
        return waitingTransforms.get();
    }

    /** Package-private observability helper for deterministic concurrency tests. */
    int getInFlightCount() {
        return inFlight.size();
    }

    /**
     * Inspects the derivative cache directory, counting only files matching the strict
     * derivative naming pattern ({@code <sha256>_v<N>_w<width>.(png|jpg)}). Never inspects
     * or modifies the uploads root.
     */
    public CacheInventory inspectCache() throws IOException {
        int count = 0;
        long totalBytes = 0;
        int tempCount = 0;
        try (var stream = Files.list(cacheDir)) {
            for (Path p : stream.toList()) {
                if (!Files.isRegularFile(p)) {
                    continue;
                }
                String name = p.getFileName().toString();
                if (DERIVATIVE_FILENAME_PATTERN.matcher(name).matches()) {
                    count++;
                    totalBytes += Files.size(p);
                } else if (name.endsWith(".tmp")) {
                    tempCount++;
                }
            }
        }
        return new CacheInventory(count, totalBytes, tempCount);
    }

    /**
     * Bounded, derivative-only cache pruning for owner-run maintenance (supports {@code dryRun=true}).
     * Only files inside {@code cacheDir} matching {@link #DERIVATIVE_FILENAME_PATTERN} are eligible;
     * original uploads are never in {@code cacheDir} and can never be touched.
     *
     * <p>Never invoked automatically on startup or schedule in Phase 1.
     */
    public CachePruneResult pruneCache(Duration maxAge, long maxTotalBytes, boolean dryRun) throws IOException {
        record Entry(Path path, String name, long size, Instant mtime) {
        }
        List<Entry> entries = new ArrayList<>();
        try (var stream = Files.list(cacheDir)) {
            for (Path p : stream.toList()) {
                if (!Files.isRegularFile(p)) {
                    continue;
                }
                String name = p.getFileName().toString();
                if (!DERIVATIVE_FILENAME_PATTERN.matcher(name).matches()) {
                    continue;
                }
                entries.add(new Entry(p, name, Files.size(p), Files.getLastModifiedTime(p).toInstant()));
            }
        }

        // Oldest first so age and size bounds evict least-recently-written derivatives first.
        entries.sort(Comparator.comparing(Entry::mtime));
        Instant cutoff = maxAge != null ? Instant.now().minus(maxAge) : null;
        long runningTotal = entries.stream().mapToLong(Entry::size).sum();

        List<String> candidates = new ArrayList<>();
        int deleted = 0;
        long freed = 0;

        for (Entry e : entries) {
            boolean expired = cutoff != null && e.mtime().isBefore(cutoff);
            boolean overBudget = maxTotalBytes > 0 && runningTotal > maxTotalBytes;
            if (!expired && !overBudget) {
                continue;
            }
            candidates.add(e.name());
            runningTotal -= e.size();
            freed += e.size();
            if (!dryRun) {
                if (Files.deleteIfExists(e.path())) {
                    deleted++;
                }
            }
        }

        return new CachePruneResult(dryRun, candidates.size(), deleted, freed, List.copyOf(candidates));
    }

    public static boolean isAllowedWidth(Integer width) {
        return width != null && ALLOWED_WIDTHS.contains(width);
    }

    /**
     * Validates a newly uploaded logo file before storing the original bytes.
     * Phase 1 accepts PNG and JPEG only, within size and pixel bounds, and verifies full decode.
     */
    public void validateNewLogoUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ImageValidationException("Logo file is empty");
        }
        if (file.getSize() > maxLogoUploadBytes) {
            throw new ImageValidationException("Logo image must be 5 MB or smaller");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new ImageValidationException("Could not read uploaded logo file");
        }
        if (bytes.length == 0 || bytes.length > maxLogoUploadBytes) {
            throw new ImageValidationException("Logo image must be 5 MB or smaller");
        }
        String format = detectPngOrJpegFormat(bytes);
        if (format == null) {
            throw new ImageValidationException("Logo must be a valid PNG or JPEG image");
        }
        BufferedImage decoded = decodeBounded(bytes, format);
        decoded.flush();
    }

    /**
     * Returns an existing cached derivative or generates and atomically caches one for
     * the given contained source file and allow-listed bounding-box width.
     */
    public DerivativeResult getOrCreateDerivative(String canonicalFilename, Path sourceFile, int targetWidth) {
        if (!isAllowedWidth(targetWidth)) {
            throw new IllegalArgumentException("Unsupported width: " + targetWidth);
        }
        String fileHash = sha256Hex(canonicalFilename.getBytes(StandardCharsets.UTF_8));
        String cacheKey = fileHash + "_" + CACHE_FORMAT_VERSION + "_w" + targetWidth;

        // Fast path: check disk cache before acquiring concurrency slots.
        Optional<DerivativeResult> existing = findCachedOnDisk(cacheKey);
        if (existing.isPresent()) {
            return existing.get();
        }

        // Single-flight deduplication per (file, version, width) key.
        CompletableFuture<DerivativeResult> newFuture = new CompletableFuture<>();
        CompletableFuture<DerivativeResult> existingFuture = inFlight.putIfAbsent(cacheKey, newFuture);
        if (existingFuture != null) {
            return awaitInFlightDuplicate(existingFuture);
        }

        try {
            // Double-check disk cache in case another thread just finished and removed its future.
            Optional<DerivativeResult> rechecked = findCachedOnDisk(cacheKey);
            if (rechecked.isPresent()) {
                newFuture.complete(rechecked.get());
                return rechecked.get();
            }

            DerivativeResult created = computeWithConcurrencyLimit(cacheKey, sourceFile, targetWidth);
            newFuture.complete(created);
            return created;
        } catch (Throwable t) {
            newFuture.completeExceptionally(t);
            if (t instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException("Failed to generate logo derivative", t);
        } finally {
            inFlight.remove(cacheKey, newFuture);
        }
    }

    /**
     * Bounds duplicate waiters for the same in-flight cold key using the same admission
     * cap and timeout as new keys. Never cancels the shared owner future on waiter timeout.
     */
    private DerivativeResult awaitInFlightDuplicate(CompletableFuture<DerivativeResult> existingFuture) {
        int currentWaiting = waitingTransforms.incrementAndGet();
        if (currentWaiting > maxWaitingTransforms) {
            waitingTransforms.decrementAndGet();
            throw new ImageTransformBusyException("Image transform waiter limit reached; try again shortly");
        }
        try {
            return existingFuture.get(acquireTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            throw new ImageTransformBusyException("Timed out waiting for in-flight image transform");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ImageTransformBusyException("Interrupted while waiting for in-flight image transform");
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException re) {
                throw re;
            }
            throw new RuntimeException("In-flight image transform failed", ex.getCause());
        } finally {
            waitingTransforms.decrementAndGet();
        }
    }

    private DerivativeResult computeWithConcurrencyLimit(String cacheKey, Path sourceFile, int targetWidth) {
        int currentWaiting = waitingTransforms.incrementAndGet();
        if (currentWaiting > maxWaitingTransforms) {
            waitingTransforms.decrementAndGet();
            throw new ImageTransformBusyException("Image transform queue is full; try again shortly");
        }
        boolean acquired = false;
        try {
            acquired = transformSemaphore.tryAcquire(acquireTimeoutMs, TimeUnit.MILLISECONDS);
            if (!acquired) {
                throw new ImageTransformBusyException("Image transform timed out waiting for worker slot");
            }
            return generateAndCache(cacheKey, sourceFile, targetWidth);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ImageTransformBusyException("Image transform interrupted");
        } finally {
            waitingTransforms.decrementAndGet();
            if (acquired) {
                transformSemaphore.release();
            }
        }
    }

    private Optional<DerivativeResult> findCachedOnDisk(String cacheKey) {
        for (String ext : new String[]{"png", "jpg"}) {
            Path candidate = cacheDir.resolve(cacheKey + "." + ext).normalize();
            if (candidate.startsWith(cacheDir) && Files.isRegularFile(candidate)) {
                try {
                    byte[] bytes = Files.readAllBytes(candidate);
                    String contentType = "png".equals(ext) ? "image/png" : "image/jpeg";
                    String etag = computeEtag(bytes);
                    return Optional.of(new DerivativeResult(candidate, contentType, bytes.length, etag, true));
                } catch (IOException ex) {
                    log.warn("Failed reading cached derivative {}: {}", candidate.getFileName(), ex.getMessage());
                }
            }
        }
        return Optional.empty();
    }

    /** Package-private/protected so deterministic unit tests can inject a latch without wall-clock sleeps. */
    protected DerivativeResult generateAndCache(String cacheKey, Path sourceFile, int targetWidth) {
        long fileSize;
        try {
            fileSize = Files.size(sourceFile);
        } catch (IOException ex) {
            throw new ImageValidationException("Could not stat source image");
        }
        if (fileSize <= 0 || fileSize > maxSourceBytes) {
            throw new ImageValidationException("Source image exceeds maximum allowed size");
        }

        byte[] originalBytes;
        try {
            originalBytes = Files.readAllBytes(sourceFile);
        } catch (IOException ex) {
            throw new ImageValidationException("Could not read source image");
        }
        if (originalBytes.length > maxSourceBytes) {
            throw new ImageValidationException("Source image exceeds maximum allowed size");
        }

        String format = detectPngOrJpegFormat(originalBytes);
        if (format == null) {
            throw new UnsupportedImageFormatException("Only PNG and JPEG formats are supported on this endpoint");
        }

        int exifOrientation = "jpeg".equals(format) ? readJpegExifOrientation(originalBytes) : 1;
        boolean sourceHasJpegMetadata = "jpeg".equals(format) && hasJpegMetadataSegments(originalBytes);
        BufferedImage decoded = decodeBounded(originalBytes, format);

        BufferedImage oriented = null;
        BufferedImage scaled = null;
        try {
            oriented = (exifOrientation != 1) ? applyExifOrientation(decoded, exifOrientation) : decoded;
            if (oriented != decoded) {
                decoded.flush();
            }

            int srcW = oriented.getWidth();
            int srcH = oriented.getHeight();
            int maxDim = Math.max(srcW, srcH);
            boolean needsDownscale = maxDim > targetWidth;

            int dstW = srcW;
            int dstH = srcH;
            if (needsDownscale) {
                double scale = (double) targetWidth / maxDim;
                dstW = Math.max(1, (int) Math.round(srcW * scale));
                dstH = Math.max(1, (int) Math.round(srcH * scale));
            }

            boolean keepPng = "png".equals(format) || oriented.getColorModel().hasAlpha();
            String outputExt = keepPng ? "png" : "jpg";
            String outputContentType = keepPng ? "image/png" : "image/jpeg";

            scaled = needsDownscale
                    ? downscaleMultiStep(oriented, dstW, dstH, keepPng)
                    : normalizeColorModel(oriented, keepPng);

            byte[] encodedBytes = encodeImage(scaled, keepPng);
            byte[] finalBytes;
            if (!needsDownscale && exifOrientation == 1 && !sourceHasJpegMetadata
                    && encodedBytes.length >= originalBytes.length) {
                // Avoid bloating already-small, metadata-free images when no downscale or orientation fix was needed.
                // Never fall back to metadata-bearing JPEG originals so public derivatives stay EXIF/comment-free.
                finalBytes = originalBytes;
            } else {
                finalBytes = encodedBytes;
            }

            Path targetPath = cacheDir.resolve(cacheKey + "." + outputExt).normalize();
            writeAtomically(targetPath, finalBytes);
            String etag = computeEtag(finalBytes);
            return new DerivativeResult(targetPath, outputContentType, finalBytes.length, etag, false);
        } finally {
            if (scaled != null && scaled != oriented) {
                scaled.flush();
            }
            if (oriented != null && oriented != decoded) {
                oriented.flush();
            }
            decoded.flush();
        }
    }

    private BufferedImage decodeBounded(byte[] bytes, String format) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format);
        if (!readers.hasNext()) {
            throw new UnsupportedImageFormatException("No ImageIO reader available for format: " + format);
        }
        ImageReader reader = readers.next();
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (iis == null) {
                throw new ImageValidationException("Malformed image stream");
            }
            reader.setInput(iis, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if (width <= 0 || height <= 0) {
                throw new ImageValidationException("Invalid image dimensions");
            }
            if (width > maxDimension || height > maxDimension) {
                throw new ImageValidationException("Image dimensions exceed maximum allowed " + maxDimension + "px");
            }
            long pixels = (long) width * (long) height;
            if (pixels > maxPixels) {
                throw new ImageValidationException("Image pixel count exceeds maximum allowed " + maxPixels + " pixels");
            }
            BufferedImage image = reader.read(0);
            if (image == null) {
                throw new ImageValidationException("Could not decode image data");
            }
            return image;
        } catch (ImageValidationException | UnsupportedImageFormatException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new ImageValidationException("Malformed or unreadable image data");
        } finally {
            reader.dispose();
        }
    }

    private BufferedImage downscaleMultiStep(BufferedImage src, int targetW, int targetH, boolean preserveAlpha) {
        int type = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage current = src;
        int w = src.getWidth();
        int h = src.getHeight();

        // Halve iteratively when shrinking > 2x for crisp edges on small logos.
        while (w / 2 > targetW && h / 2 > targetH) {
            int nextW = Math.max(targetW, w / 2);
            int nextH = Math.max(targetH, h / 2);
            BufferedImage step = renderScaled(current, nextW, nextH, type, preserveAlpha,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            if (current != src) {
                current.flush();
            }
            current = step;
            w = nextW;
            h = nextH;
        }

        BufferedImage result = renderScaled(current, targetW, targetH, type, preserveAlpha,
                RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        if (current != src) {
            current.flush();
        }
        return result;
    }

    private BufferedImage normalizeColorModel(BufferedImage src, boolean preserveAlpha) {
        int type = preserveAlpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        if (src.getType() == type) {
            return src;
        }
        return renderScaled(src, src.getWidth(), src.getHeight(), type, preserveAlpha,
                RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    }

    private BufferedImage renderScaled(BufferedImage src, int w, int h, int imageType,
            boolean preserveAlpha, Object interpolationHint) {
        BufferedImage out = new BufferedImage(w, h, imageType);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolationHint);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (!preserveAlpha) {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
            }
            g.drawImage(src, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private byte[] encodeImage(BufferedImage image, boolean asPng) {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            if (asPng) {
                if (!ImageIO.write(image, "png", baos)) {
                    throw new IOException("No PNG writer available");
                }
                return baos.toByteArray();
            }
            Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpg");
            if (!writers.hasNext()) {
                throw new IOException("No JPEG writer available");
            }
            ImageWriter writer = writers.next();
            try (ImageOutputStream ios = ImageIO.createImageOutputStream(baos)) {
                ImageWriteParam param = writer.getDefaultWriteParam();
                param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                param.setCompressionQuality(JPEG_QUALITY);
                writer.setOutput(ios);
                writer.write(null, new IIOImage(image, null, null), param);
            } finally {
                writer.dispose();
            }
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new RuntimeException("Failed to encode image derivative", ex);
        }
    }

    private void writeAtomically(Path targetPath, byte[] bytes) {
        Path tmpFile = cacheDir.resolve(targetPath.getFileName().toString() + "." + UUID.randomUUID() + ".tmp");
        try {
            Files.write(tmpFile, bytes);
            try {
                Files.move(tmpFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmpFile, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            throw new RuntimeException("Failed to write cached image derivative", ex);
        } finally {
            try {
                Files.deleteIfExists(tmpFile);
            } catch (IOException ignored) {
                // Best-effort cleanup of temp file
            }
        }
    }

    /**
     * Strictly inspects magic bytes for PNG or JPEG. Returns {@code "png"}, {@code "jpeg"},
     * or {@code null} for all other formats (including WebP, GIF, SVG, or non-images).
     */
    public static String detectPngOrJpegFormat(byte[] bytes) {
        if (bytes == null || bytes.length < 8) {
            return null;
        }
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return "png";
        }
        // JPEG: FF D8 FF
        if ((bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return "jpeg";
        }
        return null;
    }

    /**
     * Bounded reader for the standard JPEG EXIF Orientation tag (0x0112, values 1–8).
     * Returns 1 (normal) if absent or malformed.
     */
    static int readJpegExifOrientation(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 12 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return 1;
        }
        int pos = 2;
        while (pos + 4 <= jpeg.length) {
            if ((jpeg[pos] & 0xFF) != 0xFF) {
                return 1;
            }
            while (pos < jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= jpeg.length) {
                return 1;
            }
            int marker = jpeg[pos++] & 0xFF;
            if (marker == 0xD9 || marker == 0xDA) { // EOI or SOS
                return 1;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue;
            }
            if (pos + 2 > jpeg.length) {
                return 1;
            }
            int segLen = ((jpeg[pos] & 0xFF) << 8) | (jpeg[pos + 1] & 0xFF);
            if (segLen < 2 || pos + segLen > jpeg.length) {
                return 1;
            }
            if (marker == 0xE1 && segLen <= MAX_APP1_BYTES && segLen >= 16) {
                int dataStart = pos + 2;
                if (jpeg[dataStart] == 'E' && jpeg[dataStart + 1] == 'x'
                        && jpeg[dataStart + 2] == 'i' && jpeg[dataStart + 3] == 'f'
                        && jpeg[dataStart + 4] == 0 && jpeg[dataStart + 5] == 0) {
                    int tiffStart = dataStart + 6;
                    int tiffEnd = pos + segLen;
                    return parseTiffOrientation(jpeg, tiffStart, tiffEnd);
                }
            }
            pos += segLen;
        }
        return 1;
    }

    private static int parseTiffOrientation(byte[] buf, int tiffStart, int tiffEnd) {
        if (tiffStart + 8 > tiffEnd) {
            return 1;
        }
        boolean littleEndian;
        if (buf[tiffStart] == 'I' && buf[tiffStart + 1] == 'I') {
            littleEndian = true;
        } else if (buf[tiffStart] == 'M' && buf[tiffStart + 1] == 'M') {
            littleEndian = false;
        } else {
            return 1;
        }
        if (readU16(buf, tiffStart + 2, littleEndian) != 42) {
            return 1;
        }
        long ifdOffset = readU32(buf, tiffStart + 4, littleEndian);
        if (ifdOffset < 8 || tiffStart + ifdOffset + 2 > tiffEnd) {
            return 1;
        }
        int ifdPos = (int) (tiffStart + ifdOffset);
        int entries = readU16(buf, ifdPos, littleEndian);
        if (entries > 256) {
            entries = 256;
        }
        int entryPos = ifdPos + 2;
        for (int i = 0; i < entries && entryPos + 12 <= tiffEnd; i++, entryPos += 12) {
            int tag = readU16(buf, entryPos, littleEndian);
            if (tag == 0x0112) {
                int type = readU16(buf, entryPos + 2, littleEndian);
                long count = readU32(buf, entryPos + 4, littleEndian);
                if (type == 3 && count == 1) {
                    int value = readU16(buf, entryPos + 8, littleEndian);
                    return (value >= 1 && value <= 8) ? value : 1;
                }
                return 1;
            }
        }
        return 1;
    }

    private static int readU16(byte[] b, int off, boolean le) {
        return le
                ? ((b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8))
                : (((b[off] & 0xFF) << 8) | (b[off + 1] & 0xFF));
    }

    private static long readU32(byte[] b, int off, boolean le) {
        return le
                ? ((b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8)
                        | ((b[off + 2] & 0xFFL) << 16) | ((b[off + 3] & 0xFFL) << 24))
                : (((b[off] & 0xFFL) << 24) | ((b[off + 1] & 0xFFL) << 16)
                        | ((b[off + 2] & 0xFFL) << 8) | (b[off + 3] & 0xFFL));
    }

    /**
     * Applies all 8 standard EXIF orientation transforms (1–8).
     */
    static BufferedImage applyExifOrientation(BufferedImage src, int orientation) {
        int w = src.getWidth();
        int h = src.getHeight();
        boolean swap = orientation >= 5 && orientation <= 8;
        int outW = swap ? h : w;
        int outH = swap ? w : h;

        AffineTransform tx = new AffineTransform();
        switch (orientation) {
            case 2 -> { // Flip horizontal
                tx.scale(-1.0, 1.0);
                tx.translate(-w, 0);
            }
            case 3 -> { // Rotate 180
                tx.translate(w, h);
                tx.rotate(Math.PI);
            }
            case 4 -> { // Flip vertical
                tx.scale(1.0, -1.0);
                tx.translate(0, -h);
            }
            case 5 -> { // Transpose (flip horizontal + rotate 270 CW)
                tx.rotate(Math.PI / 2);
                tx.scale(1.0, -1.0);
            }
            case 6 -> { // Rotate 90 CW
                tx.translate(h, 0);
                tx.rotate(Math.PI / 2);
            }
            case 7 -> { // Transverse (flip horizontal + rotate 90 CW)
                tx.scale(-1.0, 1.0);
                tx.translate(-h, 0);
                tx.translate(0, w);
                tx.rotate(3 * Math.PI / 2);
            }
            case 8 -> { // Rotate 270 CW
                tx.translate(0, w);
                tx.rotate(3 * Math.PI / 2);
            }
            default -> {
                return src;
            }
        }

        int imageType = src.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage dst = new BufferedImage(outW, outH, imageType);
        Graphics2D g = dst.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(src, tx, null);
        } finally {
            g.dispose();
        }
        return dst;
    }

    /**
     * Checks whether a JPEG contains APP1 (EXIF/XMP), APP13 (IPTC), or COM (comment)
     * metadata segments before SOS/EOI. Used to guarantee metadata-bearing originals are
     * always re-encoded and never passed through verbatim.
     */
    static boolean hasJpegMetadataSegments(byte[] jpeg) {
        if (jpeg == null || jpeg.length < 4 || (jpeg[0] & 0xFF) != 0xFF || (jpeg[1] & 0xFF) != 0xD8) {
            return false;
        }
        int pos = 2;
        while (pos + 2 <= jpeg.length) {
            if ((jpeg[pos] & 0xFF) != 0xFF) {
                return false;
            }
            while (pos < jpeg.length && (jpeg[pos] & 0xFF) == 0xFF) {
                pos++;
            }
            if (pos >= jpeg.length) {
                return false;
            }
            int marker = jpeg[pos++] & 0xFF;
            if (marker == 0xD9 || marker == 0xDA) { // EOI or SOS
                return false;
            }
            if (marker == 0x01 || (marker >= 0xD0 && marker <= 0xD7)) {
                continue;
            }
            if (marker == 0xE1 || marker == 0xED || marker == 0xFE) { // APP1, APP13, COM
                return true;
            }
            if (pos + 2 > jpeg.length) {
                return false;
            }
            int segLen = ((jpeg[pos] & 0xFF) << 8) | (jpeg[pos + 1] & 0xFF);
            if (segLen < 2 || pos + segLen > jpeg.length) {
                return false;
            }
            pos += segLen;
        }
        return false;
    }

    static String computeEtag(byte[] servedBytes) {
        return "\"" + sha256Hex(servedBytes).substring(0, 16) + "\"";
    }

    static String sha256Hex(byte[] input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(input));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
