package com.athleticaos.backend.security;

import com.athleticaos.backend.services.TokenGenerationService;
import io.jsonwebtoken.CompressionCodecs;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.UnsupportedJwtException;
import io.jsonwebtoken.io.Encoders;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class JwtServiceTest {

    private static final String EMAIL = "player@example.com";

    @Mock private TokenGenerationService tokenGenerationService;

    private JwtService jwtService;
    private Key signingKey;

    @BeforeEach
    void setUp() {
        signingKey = Keys.secretKeyFor(SignatureAlgorithm.HS256);
        jwtService = new JwtService(tokenGenerationService);
        ReflectionTestUtils.setField(jwtService, "secretKey", Encoders.BASE64.encode(signingKey.getEncoded()));
        ReflectionTestUtils.setField(jwtService, "jwtExpiration", 3_600_000L);
        ReflectionTestUtils.setField(jwtService, "refreshExpiration", 7_200_000L);
    }

    private static UserDetails user() {
        return User.withUsername(EMAIL).password("unused").authorities("ROLE_PLAYER").build();
    }

    private static io.jsonwebtoken.JwtBuilder baseBuilder() {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setClaims(Map.of("generation", 1L))
                .setSubject(EMAIL)
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + 3_600_000L));
    }

    private static String base64Url(String value) {
        return Encoders.BASE64URL.encode(value.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void acceptsTokenFromGenerateToken() {
        when(tokenGenerationService.getCurrentGeneration()).thenReturn(1L);
        UserDetails user = user();

        String token = jwtService.generateToken(user);

        assertThat(jwtService.extractUsername(token)).isEqualTo(EMAIL);
        assertThat(jwtService.isTokenValid(token, user)).isTrue();
    }

    @Test
    void rejectsDeflateCompressedToken() {
        String token = baseBuilder()
                .compressWith(CompressionCodecs.DEFLATE)
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();

        assertThatThrownBy(() -> jwtService.extractUsername(token))
                .isInstanceOf(UnsupportedJwtException.class);
    }

    @Test
    void rejectsGzipCompressedToken() {
        String token = baseBuilder()
                .compressWith(CompressionCodecs.GZIP)
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();

        assertThatThrownBy(() -> jwtService.extractUsername(token))
                .isInstanceOf(UnsupportedJwtException.class);
    }

    @Test
    void rejectsNonStandardHeader() {
        String header = base64Url("{\"alg\":\"HS256\",\"zip\":\"DEF\"}");
        String payload = base64Url("not compressed data");
        String signature = base64Url("invalid signature");
        String token = header + "." + payload + "." + signature;

        assertThatThrownBy(() -> jwtService.extractUsername(token))
                .isInstanceOf(UnsupportedJwtException.class);
    }

    @Test
    void rejectsTokenSignedWithDifferentKey() {
        Key otherKey = Keys.secretKeyFor(SignatureAlgorithm.HS256);
        String token = baseBuilder()
                .signWith(otherKey, SignatureAlgorithm.HS256)
                .compact();

        assertThatThrownBy(() -> jwtService.extractUsername(token))
                .isInstanceOf(SignatureException.class);
    }

    @Test
    void isGenerationValidReturnsTrueForCurrentGenerationAndFalseForEarlierOrMissing() {
        when(tokenGenerationService.getCurrentGeneration()).thenReturn(1L);
        String token = jwtService.generateToken(user());

        assertThat(jwtService.isGenerationValid(token)).isTrue();

        when(tokenGenerationService.getCurrentGeneration()).thenReturn(2L);
        assertThat(jwtService.isGenerationValid(token)).isFalse();

        long now = System.currentTimeMillis();
        String withoutGeneration = Jwts.builder()
                .setSubject(EMAIL)
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + 3_600_000L))
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
        assertThat(jwtService.isGenerationValid(withoutGeneration)).isFalse();
    }
}
