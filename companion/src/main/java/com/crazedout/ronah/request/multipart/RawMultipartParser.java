package com.crazedout.ronah.request.multipart;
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

import com.crazedout.ronah.request.MultipartContentType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Byte-preserving parser for regular browser multipart/form-data requests. */
public class RawMultipartParser {

    public static List<MultipartPart> parse(byte[] body, MultipartContentType contentType) throws IOException {
        String boundary = extractBoundary(contentType.getHeader());
        if (boundary == null || boundary.isEmpty() || boundary.length() > 70 ||
                boundary.chars().anyMatch(c -> c < 32 || c > 126)) {
            throw new IOException("Missing or invalid multipart boundary");
        }
        byte[] opening = ("--" + boundary).getBytes(StandardCharsets.US_ASCII);
        byte[] delimiter = ("\r\n--" + boundary).getBytes(StandardCharsets.US_ASCII);
        byte[] headerEnd = "\r\n\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] crlf = "\r\n".getBytes(StandardCharsets.US_ASCII);
        byte[] close = "--".getBytes(StandardCharsets.US_ASCII);
        if (!matches(body, 0, opening)) throw new IOException("Missing initial multipart boundary");
        int pos = opening.length;
        List<MultipartPart> parts = new ArrayList<>();
        while (true) {
            if (matches(body, pos, close) &&
                    (pos + 2 == body.length || matches(body, pos + 2, crlf))) return parts;
            if (!matches(body, pos, crlf)) throw new IOException("Malformed multipart delimiter");
            pos += 2;
            int headersEnd = indexOf(body, headerEnd, pos);
            if (headersEnd < 0 || headersEnd - pos > 64 * 1024) throw new IOException("Invalid multipart headers");
            Map<String, String> headers = parseHeaders(new String(body, pos, headersEnd - pos, StandardCharsets.UTF_8));
            if (!headers.containsKey("content-disposition")) throw new IOException("Missing multipart Content-Disposition");
            int start = headersEnd + headerEnd.length;
            int next = indexOf(body, delimiter, start);
            while (next >= 0) {
                int after = next + delimiter.length;
                if (matches(body, after, crlf) || (matches(body, after, close) &&
                        (after + 2 == body.length || matches(body, after + 2, crlf)))) break;
                next = indexOf(body, delimiter, next + 1);
            }
            if (next < 0) throw new IOException("Missing multipart closing boundary");
            parts.add(new MultipartPart(headers, Arrays.copyOfRange(body, start, next)));
            pos = next + delimiter.length;
        }
    }

    private static int indexOf(byte[] body, byte[] needle, int start) {
        for (int i = start; i <= body.length - needle.length; i++) {
            if (matches(body, i, needle)) return i;
        }
        return -1;
    }

    private static boolean matches(byte[] body, int start, byte[] needle) {
        if (start < 0 || start > body.length - needle.length) return false;
        for (int i = 0; i < needle.length; i++) if (body[start + i] != needle[i]) return false;
        return true;
    }

    private static String extractBoundary(String contentType) {
        for (String part : contentType.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).trim().equalsIgnoreCase("boundary")) {
                String value = part.substring(eq + 1).trim();
                if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                    value = value.substring(1, value.length() - 1);
                }
                return value;
            }
        }
        return null;
    }

    private static Map<String, String> parseHeaders(String headerSection) throws IOException {
        Map<String, String> headers = new HashMap<>();
        for (String line : headerSection.split("\r\n")) {
            int colon = line.indexOf(':');
            if (colon <= 0) throw new IOException("Malformed multipart header");
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (headers.putIfAbsent(name, line.substring(colon + 1).trim()) != null) {
                throw new IOException("Duplicate multipart header");
            }
        }
        return headers;
    }
}
