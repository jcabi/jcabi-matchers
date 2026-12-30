/*
 * SPDX-FileCopyrightText: Copyright (c) 2011-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package com.jcabi.matchers;

import com.jcabi.http.Response;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.hamcrest.StringDescription;
import org.junit.jupiter.api.Test;

/**
 * Relative links resolved against a local HTTP server.
 * @since 2.0
 */
final class NoBrokenLinksRelativeTest {

    @Test
    void followsRelativeLinks() throws IOException {
        final Queue<String> requested = new ConcurrentLinkedQueue<>();
        final HttpServer server = NoBrokenLinksRelativeTest.server(requested);
        try {
            final String host = NoBrokenLinksRelativeTest.host(server);
            MatcherAssert.assertThat(
                "every kind of link resolves to an existing local resource",
                NoBrokenLinksRelativeTest.response(
                    "<head><link href='style.css'/></head><body>"
                        + "<a href='next.html'/><img src='../up.html'/>"
                        + "<a href='/root.html'/><a href=''/>"
                        + "<a href='?new=1'/><a href='#fragment'/>"
                        + "<a href='//127.0.0.1:" + server.getAddress().getPort() + "/protocol'/>"
                        + "<a href='" + host + "/absolute'/></body>"
                ),
                new NoBrokenLinks(URI.create(host + "/dir/index.html?old=1"))
            );
            MatcherAssert.assertThat(
                "the server observes each resolved path and query",
                requested, Matchers.contains(
                    "/dir/style.css", "/dir/next.html", "/up.html", "/root.html",
                    "/dir/index.html?old=1", "/dir/index.html?new=1",
                    "/dir/index.html?old=1", "/protocol", "/absolute"
                )
            );
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsMissingRelativeResource() throws IOException {
        final Queue<String> requested = new ConcurrentLinkedQueue<>();
        final HttpServer server = NoBrokenLinksRelativeTest.server(requested);
        try {
            final String host = NoBrokenLinksRelativeTest.host(server);
            final NoBrokenLinks matcher = new NoBrokenLinks(URI.create(host + "/dir/index.html"));
            MatcherAssert.assertThat(
                "missing relative resource is still a broken link",
                matcher.matches(
                    NoBrokenLinksRelativeTest.response("<body><a href='missing'/></body>")
                ),
                Matchers.is(false)
            );
            MatcherAssert.assertThat(
                "the HTTP status must be obtained even for a relative link",
                requested, Matchers.contains("/dir/missing")
            );
            final StringDescription description = new StringDescription();
            matcher.describeTo(description);
            MatcherAssert.assertThat(
                "broken link is described with its resolved absolute URI",
                description.toString(), Matchers.containsString(host + "/dir/missing")
            );
        } finally {
            server.stop(0);
        }
    }

    @Test
    void continuesToFollowAbsoluteAndRootRelativeLinks() throws IOException {
        final Queue<String> requested = new ConcurrentLinkedQueue<>();
        final HttpServer server = NoBrokenLinksRelativeTest.server(requested);
        try {
            final String host = NoBrokenLinksRelativeTest.host(server);
            MatcherAssert.assertThat(
                "root-relative and absolute links still work",
                NoBrokenLinksRelativeTest.response(
                    "<body><a href='/root.html'/><a href='" + host + "/absolute'/></body>"
                ),
                new NoBrokenLinks(URI.create(host + "/dir/index.html"))
            );
            MatcherAssert.assertThat(
                "both links were requested",
                requested, Matchers.contains("/root.html", "/absolute")
            );
        } finally {
            server.stop(0);
        }
    }

    /**
     * Starts a local HTTP server with a single failing route.
     * @param requested Request paths captured by the server
     * @return Running server
     * @throws IOException If the server cannot bind
     */
    private static HttpServer server(final Queue<String> requested) throws IOException {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
            "/",
            exchange -> {
                requested.add(exchange.getRequestURI().toString());
                final int status;
                if ("/dir/missing".equals(exchange.getRequestURI().getPath())) {
                    status = HttpURLConnection.HTTP_NOT_FOUND;
                } else {
                    status = HttpURLConnection.HTTP_OK;
                }
                exchange.sendResponseHeaders(status, -1);
                exchange.close();
            }
        );
        server.start();
        return server;
    }

    /**
     * Base address with the selected local port.
     * @param server Running server
     * @return Host URL
     */
    private static String host(final HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /**
     * A transport response holding XHTML, parsed by the real XmlResponse.
     * @param content XHTML children
     * @return Response with the document
     */
    private static Response response(final String content) {
        final String xml = "<html xmlns='http://www.w3.org/1999/xhtml'>" + content + "</html>";
        return Response.class.cast(
            Proxy.newProxyInstance(
                Response.class.getClassLoader(), new Class<?>[]{Response.class},
                (proxy, method, args) -> {
                    if (!"body".equals(method.getName()) && !"toString".equals(method.getName())) {
                        throw new AssertionError(method.getName());
                    }
                    return xml;
                }
            )
        );
    }
}
