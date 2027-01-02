package com.athleticaos.backend.utils;

import com.athleticaos.backend.audit.AuditLogger;
import com.athleticaos.backend.entities.Certificate;
import com.athleticaos.backend.services.AuditLogService;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.catalina.Valve;
import org.apache.catalina.connector.Connector;
import org.apache.catalina.connector.Request;
import org.apache.catalina.connector.Response;
import org.apache.catalina.valves.RemoteIpValve;
import org.apache.catalina.valves.ValveBase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.web.WebProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.tomcat.TomcatWebServer;
import org.springframework.boot.tomcat.autoconfigure.TomcatServerProperties;
import org.springframework.boot.tomcat.autoconfigure.TomcatWebServerFactoryCustomizer;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.web.server.autoconfigure.servlet.ServletWebServerFactoryCustomizer;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Client IP resolution with server.request.header.forwarded.strategy=web-server loaded from
 * application.yml: Spring Boot installs Tomcat's RemoteIpValve with default internal proxies when
 * building the embedded server, and ClientIpUtils reads the address it resolved.
 */
class ClientIpResolutionTest {

    private static TomcatWebServer webServer;
    private static RemoteIpValve valve;
    private static StandardEnvironment environment;

    @BeforeAll
    static void setUpServer() throws Exception {
        environment = new StandardEnvironment();
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        for (PropertySource<?> source : sources) {
            environment.getPropertySources().addLast(source);
        }

        Binder binder = Binder.get(environment);
        ServerProperties serverProperties = binder.bindOrCreate("server", ServerProperties.class);
        TomcatServerProperties tomcatProperties = binder.bindOrCreate("server.tomcat", TomcatServerProperties.class);
        WebProperties webProperties = binder.bindOrCreate("spring.web", WebProperties.class);

        TomcatServletWebServerFactory factory = new TomcatServletWebServerFactory();
        new ServletWebServerFactoryCustomizer(environment, serverProperties, List.of(), List.of(), null)
                .customize(factory);
        new TomcatWebServerFactoryCustomizer(environment, serverProperties, tomcatProperties, webProperties)
                .customize(factory);
        factory.setPort(0);

        webServer = (TomcatWebServer) factory.getWebServer(servletContext -> {
            var reg = servletContext.addServlet("ipEcho", new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
                    resp.setContentType("text/plain");
                    resp.getWriter().write(String.valueOf(ClientIpUtils.getClientIp(req)));
                }
            });
            reg.addMapping("/client-ip");
        });
        webServer.start();

        valve = Arrays.stream(webServer.getTomcat().getEngine().getPipeline().getValves())
                .filter(RemoteIpValve.class::isInstance)
                .map(RemoteIpValve.class::cast)
                .findFirst()
                .orElseThrow(() -> new AssertionError("web-server strategy from application.yml must install RemoteIpValve"));
    }

    @AfterAll
    static void tearDownServer() {
        if (webServer != null) {
            webServer.stop();
            webServer.destroy();
        }
    }

    private String resolveViaValve(String peer, String xForwardedFor) throws Exception {
        Request request = new Request(new Connector(), new org.apache.coyote.Request());
        request.setRemoteAddr(peer);
        request.setRemoteHost(peer);
        if (xForwardedFor != null) {
            request.getCoyoteRequest().getMimeHeaders().addValue("X-Forwarded-For").setString(xForwardedFor);
        }
        Response response = new Response(new org.apache.coyote.Response());
        response.setRequest(request);

        AtomicReference<String> seen = new AtomicReference<>();
        Valve capture = new ValveBase() {
            @Override
            public void invoke(Request req, Response res) {
                seen.set(ClientIpUtils.getClientIp(req));
            }
        };
        Valve originalNext = valve.getNext();
        try {
            valve.setNext(capture);
            valve.invoke(request, response);
        } finally {
            valve.setNext(originalNext);
        }
        return seen.get();
    }

    private String requestLoopback(String xForwardedFor) throws Exception {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + webServer.getPort() + "/client-ip"))
                .GET();
        if (xForwardedFor != null) {
            builder.header("X-Forwarded-For", xForwardedFor);
        }
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return response.body();
    }

    @Test
    void applicationYmlUsesNewForwardedStrategyAndDropsDeprecatedProperty() {
        assertThat(environment.containsProperty("server.forward-headers-strategy")).isFalse();
        assertThat(environment.getProperty("server.request.header.forwarded.strategy")).isEqualTo("web-server");
    }

    @Test
    void forwardedForFromLoopbackProxyIsTrusted() throws Exception {
        assertThat(requestLoopback("1.2.3.4")).isEqualTo("1.2.3.4");
        assertThat(resolveViaValve("127.0.0.1", "1.2.3.4")).isEqualTo("1.2.3.4");
    }

    @Test
    void forwardedForFromDockerBridgeProxyIsTrusted() throws Exception {
        assertThat(resolveViaValve("172.17.0.1", "1.2.3.4")).isEqualTo("1.2.3.4");
    }

    @Test
    void forwardedForFromPublicPeerIsIgnored() throws Exception {
        assertThat(resolveViaValve("203.0.113.9", "1.2.3.4")).isEqualTo("203.0.113.9");
    }

    @Test
    void noForwardedForResolvesToRemoteAddr() throws Exception {
        assertThat(resolveViaValve("203.0.113.9", null)).isEqualTo("203.0.113.9");
        assertThat(resolveViaValve("127.0.0.1", null)).isEqualTo("127.0.0.1");
        assertThat(requestLoopback(null)).isEqualTo("127.0.0.1");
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
