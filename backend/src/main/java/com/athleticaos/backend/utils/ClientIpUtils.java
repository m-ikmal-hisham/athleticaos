package com.athleticaos.backend.utils;

import jakarta.servlet.http.HttpServletRequest;

public final class ClientIpUtils {

    private ClientIpUtils() {
    }

    /**
     * Extracts the client IP address from the HTTP request.
     * <p>
     * The single place that decides the client IP. Do not read X-Forwarded-For here or anywhere
     * else: with {@code server.request.header.forwarded.strategy: web-server}, Tomcat's
     * RemoteIpValve already replaces the remote address with the X-Forwarded-For client only when
     * the direct peer is an internal proxy (our nginx), so a client-sent header from a public peer
     * is ignored.
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return request.getRemoteAddr();
    }
}
