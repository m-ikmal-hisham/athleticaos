package com.athleticaos.backend.services;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageDerivativeServiceTest {

    @TempDir
    Path tempDir;

    private ImageDerivativeService createService() {
        return new ImageDerivativeService(
                tempDir.resolve("cache").toString(),
                10 * 1024 * 1024,
                5 * 1024 * 1024,
                4096,
                16_000_000L,
                2,
                16,
                5000);
    }

    @Test
    void squarePortraitAndLandscapeTransparentPngPreserveAlphaAndAspectRatio() throws Exception {
        ImageDerivativeService service = createService();

        // 1. Square 500x500 transparent PNG
        Path squareFile = writePng(tempDir.resolve("square.png"), 500, 500, true);
        byte[] originalSquare = Files.readAllBytes(squareFile);
        var sq160 = service.getOrCreateDerivative("uuid_square.png", squareFile, 160);
        assertThat(sq160.contentType()).isEqualTo("image/png");
        assertThat(sq160.cacheHit()).isFalse();
        assertThat(sq160.contentLength()).isLessThan(originalSquare.length);
        BufferedImage sqImg = ImageIO.read(sq160.cachedFile().toFile());
        assertThat(sqImg.getWidth()).isEqualTo(160);
        assertThat(sqImg.getHeight()).isEqualTo(160);
        assertThat(sqImg.getColorModel().hasAlpha()).isTrue();
        // Corner pixel remains fully transparent
        assertThat((sqImg.getRGB(0, 0) >>> 24) & 0xFF).isEqualTo(0);
        // Original file untouched
        assertThat(Files.readAllBytes(squareFile)).isEqualTo(originalSquare);

        // 2. Portrait 200x500 -> bounding box 160 gives 64x160 (NOT 160 wide)
        Path portraitFile = writePng(tempDir.resolve("portrait.png"), 200, 500, true);
        var port160 = service.getOrCreateDerivative("uuid_portrait.png", portraitFile, 160);
        BufferedImage portImg = ImageIO.read(port160.cachedFile().toFile());
        assertThat(portImg.getHeight()).isEqualTo(160);
        assertThat(portImg.getWidth()).isEqualTo(64);
        assertThat(portImg.getColorModel().hasAlpha()).isTrue();

        // 3. Landscape 500x200 -> bounding box 160 gives 160x64
        Path landscapeFile = writePng(tempDir.resolve("landscape.png"), 500, 200, true);
        var land160 = service.getOrCreateDerivative("uuid_landscape.png", landscapeFile, 160);
        BufferedImage landImg = ImageIO.read(land160.cachedFile().toFile());
        assertThat(landImg.getWidth()).isEqualTo(160);
        assertThat(landImg.getHeight()).isEqualTo(64);
    }

    @Test
    void tinyImageIsNeverUpscaledAndDoesNotBloat() throws Exception {
        ImageDerivativeService service = createService();
        Path tinyFile = writePng(tempDir.resolve("tiny.png"), 48, 32, true);
        byte[] original = Files.readAllBytes(tinyFile);

        var deriv = service.getOrCreateDerivative("uuid_tiny.png", tinyFile, 320);
        BufferedImage img = ImageIO.read(deriv.cachedFile().toFile());
        assertThat(img.getWidth()).isEqualTo(48);
        assertThat(img.getHeight()).isEqualTo(32);
        assertThat(deriv.contentLength()).isLessThanOrEqualTo(original.length);
    }

    @Test
    void diskCacheReusedAndConcurrentRequestsProduceIdenticalResultWithoutTempLeak() throws Exception {
        ImageDerivativeService service = createService();
        Path src = writePng(tempDir.resolve("crest.png"), 500, 500, true);

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<ImageDerivativeService.DerivativeResult>> tasks = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                tasks.add(() -> service.getOrCreateDerivative("uuid_crest.png", src, 96));
            }
            List<Future<ImageDerivativeService.DerivativeResult>> futures = pool.invokeAll(tasks);
            Set<String> etags = futures.stream()
                    .map(f -> {
                        try {
                            return f.get().etag();
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    })
                    .collect(Collectors.toSet());
            assertThat(etags).hasSize(1);
        } finally {
            pool.shutdownNow();
        }

        // Second sequential call must hit disk cache
        var second = service.getOrCreateDerivative("uuid_crest.png", src, 96);
        assertThat(second.cacheHit()).isTrue();

        // No lingering .tmp files in cache directory
        try (var stream = Files.list(service.getCacheDir())) {
            List<String> tmpFiles = stream
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".tmp"))
                    .toList();
            assertThat(tmpFiles).isEmpty();
        }
    }

    @Test
    void exifOrientationAll8CasesAppliedPixelPositionsVerifiedAndMetadataStripped() throws Exception {
        ImageDerivativeService service = createService();
        // Asymmetric 120x80 JPEG with RED at top-left and BLUE at top-right on white background
        byte[] baseJpeg = createDirectionalJpegBytes(120, 80);

        for (int orientation = 1; orientation <= 8; orientation++) {
            byte[] withExif = injectExifOrientation(baseJpeg, orientation);
            assertThat(ImageDerivativeService.readJpegExifOrientation(withExif)).isEqualTo(orientation);
            assertThat(ImageDerivativeService.hasJpegMetadataSegments(withExif)).isTrue();

            Path file = tempDir.resolve("orient_" + orientation + ".jpg");
            Files.write(file, withExif);
            var deriv = service.getOrCreateDerivative("uuid_orient_" + orientation + ".jpg", file, 320);
            assertThat(deriv.contentType()).isEqualTo("image/jpeg");

            byte[] servedBytes = Files.readAllBytes(deriv.cachedFile());
            // ALL 8 orientations (including orientation 1!) must strip EXIF APP1 metadata
            assertThat(ImageDerivativeService.hasJpegMetadataSegments(servedBytes)).isFalse();
            assertThat(ImageDerivativeService.readJpegExifOrientation(servedBytes)).isEqualTo(1);

            BufferedImage out = ImageIO.read(new ByteArrayInputStream(servedBytes));
            int w = out.getWidth();
            int h = out.getHeight();
            if (orientation >= 5) {
                assertThat(w).isEqualTo(80);
                assertThat(h).isEqualTo(120);
            } else {
                assertThat(w).isEqualTo(120);
                assertThat(h).isEqualTo(80);
            }

            // Verify actual transformed corner pixel positions for all 8 standard EXIF orientations:
            // Original: RED = top-left (TL), BLUE = top-right (TR)
            int tl = out.getRGB(8, 8);
            int tr = out.getRGB(w - 9, 8);
            int bl = out.getRGB(8, h - 9);
            int br = out.getRGB(w - 9, h - 9);
            switch (orientation) {
                case 1 -> { assertRed(tl); assertBlue(tr); } // Normal
                case 2 -> { assertRed(tr); assertBlue(tl); } // Flip horizontal
                case 3 -> { assertRed(br); assertBlue(bl); } // Rotate 180
                case 4 -> { assertRed(bl); assertBlue(br); } // Flip vertical
                case 5 -> { assertRed(tl); assertBlue(bl); } // Transpose
                case 6 -> { assertRed(tr); assertBlue(br); } // Rotate 90 CW
                case 7 -> { assertRed(br); assertBlue(tr); } // Transverse
                case 8 -> { assertRed(bl); assertBlue(tl); } // Rotate 270 CW
            }
        }
    }

    @Test
    void duplicateWaitersAreBoundedAndOwnerCompletesOnceAndRecoversAfterError() throws Exception {
        Path src = writePng(tempDir.resolve("popular.png"), 300, 300, true);
        CountDownLatch ownerEntered = new CountDownLatch(1);
        CountDownLatch releaseOwner = new CountDownLatch(1);
        AtomicInteger computeCalls = new AtomicInteger(0);
        AtomicBoolean failNext = new AtomicBoolean(false);

        // maxWaitingTransforms = 2: owner uses 1 slot inside computeWithConcurrencyLimit,
        // leaving 1 slot for a duplicate waiter, and any 2nd duplicate waiter is immediately rejected.
        ImageDerivativeService service = new ImageDerivativeService(
                tempDir.resolve("bounded-cache").toString(),
                10 * 1024 * 1024,
                5 * 1024 * 1024,
                4096,
                16_000_000L,
                1,
                2,
                5000) {
            @Override
            protected DerivativeResult generateAndCache(String cacheKey, Path sourceFile, int targetWidth) {
                computeCalls.incrementAndGet();
                ownerEntered.countDown();
                try {
                    assertThat(releaseOwner.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
                if (failNext.get()) {
                    throw new ImageValidationException("Simulated failure");
                }
                return super.generateAndCache(cacheKey, sourceFile, targetWidth);
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            // 1. Start owner thread for cold key
            Future<ImageDerivativeService.DerivativeResult> ownerFuture = pool.submit(
                    () -> service.getOrCreateDerivative("uuid_popular.png", src, 160));
            assertThat(ownerEntered.await(5, TimeUnit.SECONDS)).isTrue();

            // 2. Start 1st duplicate waiter (occupies waiting slot 2 of 2)
            Future<ImageDerivativeService.DerivativeResult> admittedWaiter = pool.submit(
                    () -> service.getOrCreateDerivative("uuid_popular.png", src, 160));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (service.getWaitingCount() < 2 && System.nanoTime() < deadline) {
                Thread.onSpinWait();
            }
            assertThat(service.getWaitingCount()).isEqualTo(2);

            // 3. 2nd duplicate waiter exceeds maxWaitingTransforms (2) -> immediately throws busy without blocking
            assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_popular.png", src, 160))
                    .isInstanceOf(ImageDerivativeService.ImageTransformBusyException.class);

            // 4. Release owner: owner and admitted waiter both succeed, compute ran exactly once
            releaseOwner.countDown();
            var ownerResult = ownerFuture.get(5, TimeUnit.SECONDS);
            var waiterResult = admittedWaiter.get(5, TimeUnit.SECONDS);
            assertThat(waiterResult.etag()).isEqualTo(ownerResult.etag());
            assertThat(computeCalls.get()).isEqualTo(1);
            assertThat(service.getWaitingCount()).isEqualTo(0);
            assertThat(service.getInFlightCount()).isEqualTo(0);

            // 5. Error recovery: failing owner cleans up inFlight and waitingCount so next call succeeds
            failNext.set(true);
            assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_popular.png", src, 96))
                    .isInstanceOf(ImageDerivativeService.ImageValidationException.class);
            assertThat(service.getWaitingCount()).isEqualTo(0);
            assertThat(service.getInFlightCount()).isEqualTo(0);

            failNext.set(false);
            var recovered = service.getOrCreateDerivative("uuid_popular.png", src, 96);
            assertThat(recovered.contentLength()).isGreaterThan(0);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cacheInspectAndPruneOnlyTouchesDerivativesNeverOriginals() throws Exception {
        ImageDerivativeService service = createService();
        Path src = writePng(tempDir.resolve("orig.png"), 300, 300, true);
        service.getOrCreateDerivative("uuid_orig.png", src, 96);
        service.getOrCreateDerivative("uuid_orig.png", src, 160);
        // Non-derivative file in cache dir must be ignored by inspect & prune
        Path unrelated = service.getCacheDir().resolve("README.txt");
        Files.writeString(unrelated, "keep");

        var inv = service.inspectCache();
        assertThat(inv.derivativeCount()).isEqualTo(2);
        assertThat(inv.totalBytes()).isGreaterThan(0);
        assertThat(inv.tempFileCount()).isEqualTo(0);

        // Dry run identifies both derivatives without deleting anything
        var dry = service.pruneCache(Duration.ZERO, 0, true);
        assertThat(dry.dryRun()).isTrue();
        assertThat(dry.matchedCount()).isEqualTo(2);
        assertThat(dry.deletedCount()).isEqualTo(0);
        assertThat(service.inspectCache().derivativeCount()).isEqualTo(2);

        // Real prune removes derivatives only, leaves unrelated & original untouched
        var pruned = service.pruneCache(Duration.ZERO, 0, false);
        assertThat(pruned.deletedCount()).isEqualTo(2);
        assertThat(service.inspectCache().derivativeCount()).isEqualTo(0);
        assertThat(Files.exists(unrelated)).isTrue();
        assertThat(Files.exists(src)).isTrue();
    }

    @Test
    void rejectsMalformedOversizedPixelBombAndUnsupportedFormats() throws Exception {
        ImageDerivativeService service = createService();

        // Malformed bytes with PNG header
        Path badPng = tempDir.resolve("bad.png");
        Files.write(badPng, new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3});
        assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_bad.png", badPng, 160))
                .isInstanceOf(ImageDerivativeService.ImageValidationException.class);

        // Pixel-bomb PNG header claiming 5000x5000 (25 MP > 16 MP limit) rejected BEFORE full decode
        Path bombPng = tempDir.resolve("bomb.png");
        Files.write(bombPng, craftPngWithHeaderDimensions(5000, 5000));
        assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_bomb.png", bombPng, 160))
                .isInstanceOf(ImageDerivativeService.ImageValidationException.class)
                .hasMessageContaining("maximum allowed");

        // SVG, WebP, GIF rejected by derivative endpoint (Phase 1 is PNG/JPEG only)
        Path svgFile = tempDir.resolve("logo.svg");
        Files.writeString(svgFile, "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>");
        assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_logo.svg", svgFile, 160))
                .isInstanceOf(ImageDerivativeService.UnsupportedImageFormatException.class);

        Path webpFile = tempDir.resolve("logo.webp");
        Files.write(webpFile, "RIFF\u0000\u0000\u0000\u0000WEBP".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_logo.webp", webpFile, 160))
                .isInstanceOf(ImageDerivativeService.UnsupportedImageFormatException.class);

        Path gifFile = tempDir.resolve("logo.gif");
        Files.write(gifFile, "GIF89a\u0001\u0000\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1));
        assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_logo.gif", gifFile, 160))
                .isInstanceOf(ImageDerivativeService.UnsupportedImageFormatException.class);

        // New logo upload validation rejects SVG, WebP, oversized, and pixel bomb, accepts valid PNG
        assertThatThrownBy(() -> service.validateNewLogoUpload(
                new MockMultipartFile("file", "x.svg", "image/svg+xml", "<svg/>".getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(ImageDerivativeService.ImageValidationException.class);
        assertThatThrownBy(() -> service.validateNewLogoUpload(
                new MockMultipartFile("file", "bomb.png", "image/png", craftPngWithHeaderDimensions(5000, 5000))))
                .isInstanceOf(ImageDerivativeService.ImageValidationException.class);

        Path validPng = writePng(tempDir.resolve("valid.png"), 256, 256, true);
        service.validateNewLogoUpload(
                new MockMultipartFile("file", "valid.png", "image/png", Files.readAllBytes(validPng)));
    }

    @Test
    void rejectsDisallowedWidths() throws Exception {
        ImageDerivativeService service = createService();
        Path validPng = writePng(tempDir.resolve("valid2.png"), 256, 256, true);
        for (int bad : new int[]{0, -1, 64, 100, 640, 1024}) {
            assertThatThrownBy(() -> service.getOrCreateDerivative("uuid_valid2.png", validPng, bad))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // --- Helpers ---

    private static Path writePng(Path path, int w, int h, boolean alpha) throws IOException {
        BufferedImage img = new BufferedImage(w, h, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            if (!alpha) {
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, w, h);
            }
            // Draw a colourful crest in the centre so PNG compression has realistic detail
            g.setColor(new Color(0x0B, 0x3D, 0x91, 255));
            g.fillOval(w / 6, h / 6, (w * 2) / 3, (h * 2) / 3);
            g.setColor(new Color(0xD9, 0x77, 0x06, 255));
            g.fillRect(w / 3, h / 3, w / 3, h / 3);
        } finally {
            g.dispose();
        }
        ImageIO.write(img, "png", path.toFile());
        return path;
    }

    private static byte[] createDirectionalJpegBytes(int w, int h) throws IOException {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);
            g.setColor(Color.RED);
            g.fillRect(0, 0, 30, 24);
            g.setColor(Color.BLUE);
            g.fillRect(w - 30, 0, 30, 24);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", baos);
        return baos.toByteArray();
    }

    private static void assertRed(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        assertThat(r).isGreaterThan(180);
        assertThat(g).isLessThan(80);
        assertThat(b).isLessThan(80);
    }

    private static void assertBlue(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        assertThat(b).isGreaterThan(180);
        assertThat(r).isLessThan(80);
        assertThat(g).isLessThan(80);
    }

    private static byte[] injectExifOrientation(byte[] jpeg, int orientation) {
        // Minimal APP1 Exif big-endian TIFF with 1 IFD0 entry (tag 0x0112, SHORT, count 1, value orientation)
        byte[] tiff = new byte[]{
                'M', 'M', 0x00, 0x2A,
                0x00, 0x00, 0x00, 0x08, // IFD0 offset = 8
                0x00, 0x01,             // 1 entry
                0x01, 0x12,             // Tag: Orientation
                0x00, 0x03,             // Type: SHORT
                0x00, 0x00, 0x00, 0x01, // Count: 1
                0x00, (byte) orientation, 0x00, 0x00,
                0x00, 0x00, 0x00, 0x00  // Next IFD offset
        };
        int segLen = 2 + 6 + tiff.length;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(jpeg, 0, 2); // SOI FF D8
        out.write(0xFF);
        out.write(0xE1);
        out.write((segLen >> 8) & 0xFF);
        out.write(segLen & 0xFF);
        out.writeBytes(new byte[]{'E', 'x', 'i', 'f', 0, 0});
        out.writeBytes(tiff);
        out.write(jpeg, 2, jpeg.length - 2);
        return out.toByteArray();
    }

    private static byte[] craftPngWithHeaderDimensions(int width, int height) {
        byte[] header = new byte[33];
        // PNG signature
        byte[] sig = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        System.arraycopy(sig, 0, header, 0, 8);
        // IHDR length = 13
        header[11] = 13;
        // Chunk type "IHDR"
        header[12] = 'I';
        header[13] = 'H';
        header[14] = 'D';
        header[15] = 'R';
        // Width (big endian)
        header[16] = (byte) (width >>> 24);
        header[17] = (byte) (width >>> 16);
        header[18] = (byte) (width >>> 8);
        header[19] = (byte) width;
        // Height (big endian)
        header[20] = (byte) (height >>> 24);
        header[21] = (byte) (height >>> 16);
        header[22] = (byte) (height >>> 8);
        header[23] = (byte) height;
        header[24] = 8; // bit depth
        header[25] = 6; // RGBA
        // Dummy CRC
        Arrays.fill(header, 29, 33, (byte) 0);
        return header;
    }
}
