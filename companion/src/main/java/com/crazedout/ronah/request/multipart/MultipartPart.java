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

import com.crazedout.ronah.request.HttpRequest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MultipartPart {
    public Map<String, String> headers;
    public Map<String, String> fields;
    public byte[] body;

    /**
     * Creates a Multipart Part.
     * @param headers Map headers
     * @param body byte[] content.
     */
    public MultipartPart(Map<String, String> headers, byte[] body) {
        this.headers = headers;
        this.body = body;
        this.fields = new HashMap<>();
        String cp = headers.get("content-disposition");
        if (cp == null) return;
        // Split disposition parameters outside quoted strings. A filename can contain ';' or '='.
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                ";\\s*([^=;]+)=\\s*(?:\"([^\"]*)\"|([^;]*))").matcher(cp);
        while (m.find()) {
            String value = m.group(2) != null ? m.group(2) : m.group(3).trim();
            fields.put(m.group(1).trim().toLowerCase(java.util.Locale.ROOT), value);
        }
    }

    /**
     * IS this a MultipartPart that is an upload File.
     * @return true/false.
     */
    public boolean isFile(){
        return fields.containsKey("filename");
    }

    /**
     * Gets the filename id this is an upload file
     * @return String filename.
     */
    public String getFileName(){
        return fields.get("filename");
    }

    /**
     * Gets a headers value
     * @param key String key
     * @return String value
     */
    public String getHeader(String key) {
        return headers.get(key.toLowerCase());
    }

    public String getField(String field){
        return this.fields.get(field);
    }

    /**
     * Gets only the MutilpartPart's that is uploaded files.
     * @param request Request
     * @return List MultipartPart files uploads.
     */
    public static List<MultipartPart> getFileParts(HttpRequest request){
        return request.getMultiParts().stream().filter(MultipartPart::isFile).toList();
    }

}
