package com.crazedout.ronah.api;
/*
 * Ronah REST Server
 * Copyright (c) 2026 Fredrik Roos.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 * mail: info@crazedout.com
 */

import com.crazedout.ronah.service.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Base64;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Builds escaped endpoint metadata for the static Ronah API Explorer.
 * No mutable global state, generated JavaScript or third-party UI dependencies.
 */
public class APIFactory {

    // Kept public for callers of the old public parse method.
    public APIFactory() {}

    public static String getHTML(Class<?> service) {
        return getHTML(service, null);
    }

    public static String getHTML(Class<?> service, String path) {
        Objects.requireNonNull(service, "service");
        return render(service, service.getSimpleName(), path);
    }

    public String parse(Class<?> service, String path) {
        return getHTML(service, path);
    }

    static String render(Service service, String path) {
        String name = service.getName();
        return render(service.getClass(), name == null ? service.getClass().getSimpleName() : name, path);
    }

    private static String render(Class<?> type, String serviceName, String path) {
        StringBuilder html = new StringBuilder();
        for (APIIntrospector.Endpoint e : APIIntrospector.discover(type, serviceName, path)) {
            html.append("<section hidden data-endpoint");
            attr(html, "service", e.service());
            attr(html, "owner", e.owner());
            attr(html, "name", e.name());
            attr(html, "description", e.description());
            attr(html, "method", e.method());
            attr(html, "path", e.path());
            attr(html, "content-type", e.contentType());
            attr(html, "response", e.response());
            attr(html, "enforce", Boolean.toString(e.enforceParams()));
            attr(html, "basic-auth", Boolean.toString(e.basicAuth()));
            attr(html, "realm", e.realm());
            html.append(">\n");
            for (APIIntrospector.Argument p : e.arguments()) {
                html.append("<span data-param");
                attr(html, "name", p.name());
                attr(html, "type", p.type());
                attr(html, "kind", p.kind());
                attr(html, "name-present", Boolean.toString(p.namePresent()));
                html.append("></span>\n");
            }
            html.append("</section>\n");
        }
        return html.toString();
    }

    private static void attr(StringBuilder out, String key, String value) {
        out.append(" data-").append(key).append("=\"");
        // These values go only into quoted HTML attributes, never a JS context.
        for (int i = 0; i < value.length(); i++) {
            switch (value.charAt(i)) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#39;");
                case '\r' -> out.append("&#13;");
                case '\n' -> out.append("&#10;");
                default -> out.append(value.charAt(i));
            }
        }
        out.append('"');
    }

    public static String getHead(Class<?> context) {
        return resource(context, "/api_head.html");
    }

    public static String getTail(Class<?> context) {
        return resource(context, "/api_tail.html");
    }

    /** CSP authorizes only the static resources served with this page. */
    static String contentSecurityPolicy(String head, String tail) {
        return "default-src 'none'; script-src " + hash(tail, "script") +
                "; style-src " + hash(head, "style") +
                "; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'";
    }

    private static String hash(String html, String tag) {
        String normalized = html.replace("\r\n", "\n").replace('\r', '\n');
        String opening = "<" + tag + ">", closing = "</" + tag + ">";
        int start = normalized.indexOf(opening);
        int end = normalized.indexOf(closing, start + opening.length());
        if (start < 0 || end < 0) throw new IllegalStateException("Missing API Explorer " + tag);
        String content = normalized.substring(start + opening.length(), end);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8));
            return "'sha256-" + Base64.getEncoder().encodeToString(digest) + "'";
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    private static String resource(Class<?> context, String name) {
        Objects.requireNonNull(context, "context");
        try (InputStream input = context.getResourceAsStream(name)) {
            if (input == null) {
                throw new IllegalStateException("Missing Ronah API Explorer resource: " + name);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read Ronah API Explorer resource: " + name, ex);
        }
    }
}
