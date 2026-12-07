package com.athleticaos.backend.services;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Encodes and decodes opaque, immutable, URL-safe asset identifiers for public logos.
 *
 * <p>Format (26 raw bytes -> 35 Base64url chars without padding):
 * {@code [version:1][entityType:1][entityUuid:16][sha256(canonicalFilename)[0..7]:8]}.
 *
 * <p>No database schema change is required: the server decodes the entity type and UUID,
 * verifies live public visibility in the database, and confirms the 8-byte filename digest
 * matches the entity's current local {@code logoUrl} before touching the filesystem.
 */
public final class PublicLogoAssetToken {

    public static final byte VERSION_1 = 1;
    private static final int RAW_LENGTH = 26;
    private static final int ENCODED_LENGTH = 35;
    private static final int HASH_PREFIX_LENGTH = 8;

    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();

    private PublicLogoAssetToken() {
    }

    public enum EntityType {
        ORGANISATION((byte) 1),
        TEAM((byte) 2),
        TOURNAMENT((byte) 3);

        private final byte code;

        EntityType(byte code) {
            this.code = code;
        }

        public byte code() {
            return code;
        }

        public static Optional<EntityType> fromCode(byte code) {
            for (EntityType type : values()) {
                if (type.code == code) {
                    return Optional.of(type);
                }
            }
            return Optional.empty();
        }
    }

    public record DecodedToken(EntityType entityType, UUID entityId, byte[] filenameHashPrefix) {

        public boolean matchesFilename(String canonicalFilename) {
            if (canonicalFilename == null || canonicalFilename.isBlank()) {
                return false;
            }
            byte[] expected = sha256Prefix(canonicalFilename);
            return MessageDigest.isEqual(this.filenameHashPrefix, expected);
        }
    }

    public static String encode(EntityType entityType, UUID entityId, String canonicalFilename) {
        if (entityType == null || entityId == null || canonicalFilename == null || canonicalFilename.isBlank()) {
            throw new IllegalArgumentException("Entity type, entity ID, and canonical filename are required");
        }
        byte[] hashPrefix = sha256Prefix(canonicalFilename);
        ByteBuffer buf = ByteBuffer.allocate(RAW_LENGTH);
        buf.put(VERSION_1);
        buf.put(entityType.code());
        buf.putLong(entityId.getMostSignificantBits());
        buf.putLong(entityId.getLeastSignificantBits());
        buf.put(hashPrefix);
        return URL_ENCODER.encodeToString(buf.array());
    }

    public static Optional<DecodedToken> decode(String assetId) {
        if (assetId == null || assetId.length() != ENCODED_LENGTH) {
            return Optional.empty();
        }
        for (int i = 0; i < assetId.length(); i++) {
            char c = assetId.charAt(i);
            boolean valid = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-' || c == '_';
            if (!valid) {
                return Optional.empty();
            }
        }
        byte[] raw;
        try {
            raw = URL_DECODER.decode(assetId);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
        if (raw.length != RAW_LENGTH) {
            return Optional.empty();
        }
        if (raw[0] != VERSION_1) {
            return Optional.empty();
        }
        Optional<EntityType> entityType = EntityType.fromCode(raw[1]);
        if (entityType.isEmpty()) {
            return Optional.empty();
        }
        ByteBuffer buf = ByteBuffer.wrap(raw, 2, 16);
        UUID entityId = new UUID(buf.getLong(), buf.getLong());
        byte[] hashPrefix = new byte[HASH_PREFIX_LENGTH];
        System.arraycopy(raw, 18, hashPrefix, 0, HASH_PREFIX_LENGTH);
        return Optional.of(new DecodedToken(entityType.get(), entityId, hashPrefix));
    }

    static byte[] sha256Prefix(String canonicalFilename) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(canonicalFilename.getBytes(StandardCharsets.UTF_8));
            byte[] prefix = new byte[HASH_PREFIX_LENGTH];
            System.arraycopy(digest, 0, prefix, 0, HASH_PREFIX_LENGTH);
            return prefix;
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
