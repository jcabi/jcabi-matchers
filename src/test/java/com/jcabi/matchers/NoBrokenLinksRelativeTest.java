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
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.hamcrest.StringDescription;
import org.junit.jupiter.api.Test;

/**
 * Relative links resolved against a local HTTP server.
 *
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
                "every kind of link resolves and requests the expected path and query",
                List.of(
                    new NoBrokenLinks(URI.create(host.concat("/dir/index.html?old=1"))).matches(
                        NoBrokenLinksRelativeTest.response(
                            String.join(
                                "",
                                "<head><link href='style.css'/></head><body>",
                                "<a href='next.html'/><img src='../up.html'/>",
                                "<a href='/root.html'/><a href=''/>",
                                "<a href='?new=1'/><a href='#fragment'/>",
                                String.format(
                                    "<a href='//127.0.0.1:%d/protocol'/>",
                                    server.getAddress().getPort()
                                ),
                                String.format("<a href='%s/absolute'/></body>", host)
                            )
                        )
                    ),
                    List.copyOf(requested)
                ),
                Matchers.equalTo(
                    List.of(
                        true,
                        List.of(
                            "/dir/style.css", "/dir/next.html", "/up.html", "/root.html",
                            "/dir/index.html?old=1", "/dir/index.html?new=1",
                            "/dir/index.html?old=1", "/protocol", "/absolute"
                        )
                    )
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
            final NoBrokenLinks matcher = new NoBrokenLinks(
                URI.create(host.concat("/dir/index.html"))
            );
            final boolean matched = matcher.matches(
                NoBrokenLinksRelativeTest.response("<body><a href='missing'/></body>")
            );
            final StringDescription description = new StringDescription();
            matcher.describeTo(description);
            MatcherAssert.assertThat(
                "a missing resource is requested and reported using its absolute URI",
                List.of(
                    matched, List.copyOf(requested),
                    description.toString().contains(host.concat("/dir/missing"))
                ),
                Matchers.equalTo(List.of(false, List.of("/dir/missing"), true))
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
                "root-relative and absolute links both work and are requested",
                List.of(
                    new NoBrokenLinks(URI.create(host.concat("/dir/index.html"))).matches(
                        NoBrokenLinksRelativeTest.response(
                            String.format(
                                "<body><a href='/root.html'/><a href='%s/absolute'/></body>", host
                            )
                        )
                    ),
                    List.copyOf(requested)
                ),
                Matchers.equalTo(List.of(true, List.of("/root.html", "/absolute")))
            );
        } finally {
            server.stop(0);
        }
    }

    private static HttpServer server(final Queue<String> requested) throws IOException {
        final HttpServer server = HttpServer.create(
            new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 0), 0
        );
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

    private static String host(final HttpServer server) {
        return String.format("http://127.0.0.1:%d", server.getAddress().getPort());
    }

    private static Response response(final String content) {
        final String xml = String.join(
            "", "<html xmlns='http://www.w3.org/1999/xhtml'>", content, "</html>"
        );
        return Response.class.cast(
            Proxy.newProxyInstance(
                Thread.currentThread().getContextClassLoader(), new Class<?>[]{Response.class},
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
