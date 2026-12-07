package com.athleticaos.backend.utils;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.entities.Certificate;
import com.athleticaos.backend.services.AuditLogService;
import org.apache.catalina.Valve;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.RemoteIpValve;
import org.apache.catalina.valves.ValveBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.autoconfigure.web.embedded.TomcatWebServerFactoryCustomizer;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Client IP resolution with server.forward-headers-strategy=native: Spring Boot installs Tomcat's
 * RemoteIpValve with default internal proxies, and ClientIpUtils reads the address it resolved.
 */
class ClientIpResolutionTest {

    private RemoteIpValve valve;

    @BeforeEach
    void setUp() {
        // Same customisation Spring Boot applies at startup for forward-headers-strategy: native
        ServerProperties serverProperties = new ServerProperties();
        serverProperties.setForwardHeadersStrategy(ServerProperties.ForwardHeadersStrategy.NATIVE);
        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new TomcatWebServerFactoryCustomizer(new MockEnvironment(), serverProperties).customize(factory);

        valve = factory.getEngineValves().stream()
                .filter(RemoteIpValve.class::isInstance)
                .map(RemoteIpValve.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("native strategy must install RemoteIpValve"));
    }

    private String resolve(String peer, String xForwardedFor) throws Exception {
        Request request = new Request(new Connector());
        request.setCoyoteRequest(new org.apache.coyote.Request());
        request.setRemoteAddr(peer);
        request.setRemoteHost(peer);
        if (xForwardedFor != null) {
            request.getCoyoteRequest().getMimeHeaders().addValue("X-Forwarded-For").setString(xForwardedFor);
        }
        Response response = new Response();
        response.setCoyoteResponse(new org.apache.coyote.Response());
        response.setRequest(request);

        AtomicReference<String> seen = new AtomicReference<>();
        Valve capture = new ValveBase() {
            @Override
            public void invoke(Request req, Response res) {
                seen.set(ClientIpUtils.getClientIp(req));
            }
        };
        valve.setNext(capture);
        valve.invoke(request, response);
        return seen.get();
    }

    @Test
    void forwardedForFromLoopbackProxyIsTrusted() throws Exception {
        assertThat(resolve("127.0.0.1", "1.2.3.4")).isEqualTo("1.2.3.4");
    }

    @Test
    void forwardedForFromDockerBridgeProxyIsTrusted() throws Exception {
        assertThat(resolve("172.17.0.1", "1.2.3.4")).isEqualTo("1.2.3.4");
    }

    @Test
    void forwardedForFromPublicPeerIsIgnored() throws Exception {
        assertThat(resolve("203.0.113.9", "1.2.3.4")).isEqualTo("203.0.113.9");
    }

    @Test
    void noForwardedForResolvesToRemoteAddr() throws Exception {
        assertThat(resolve("203.0.113.9", null)).isEqualTo("203.0.113.9");
        assertThat(resolve("127.0.0.1", null)).isEqualTo("127.0.0.1");
    }

    @Test
    void nullRequestResolvesToNull() {
        assertThat(ClientIpUtils.getClientIp(null)).isNull();
    }

    @Test
    void auditLoggerUsesClientIpUtilsAndIgnoresRawForwardedForHeader() {
        AuditLogService auditLogService = mock(AuditLogService.class);
        AuditLogger auditLogger = new AuditLogger(auditLogService);
        Certificate certificate = mock(Certificate.class);
        when(certificate.getId()).thenReturn(UUID.randomUUID());
        when(certificate.getRecipientName()).thenReturn("Recipient");
        when(certificate.getCode()).thenReturn("CODE-1");

        // Header reaches the app untouched (valve did not trust the peer): it must not be used
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.9");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        request.addHeader("User-Agent", "TestBrowser/1.0");

        auditLogger.logCertificateRevoked(certificate, request);

        verify(auditLogService).log(any(), eq("203.0.113.9"), eq("TestBrowser/1.0"));
    }
}
