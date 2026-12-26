package com.crazedout.ronah;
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

import com.crazedout.ronah.request.multipart.RawMultipartParser;
import com.crazedout.ronah.request.ContentType;
import com.crazedout.ronah.request.HttpRequest;
import com.crazedout.ronah.request.MultipartContentType;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * This class acts as parser for incoming HTTP calls.
 * Creates HttpRequest object accordingly to the client request.
 * Calls the Repository for the correct Service to handle this Request.
 */
public final class HttpHandler {

    /**
     * Constructor
     * @param s Client socket.
     */
    public HttpHandler(Socket s, RonahHttpServer.ClientCounter counter) {
        counter.add();
        try {
            parseRequest(s.getInputStream(), s.getOutputStream(), (InetSocketAddress) s.getRemoteSocketAddress());
            s.close();
        }catch(Exception ex){
            RonahHttpServer.logger.warning("Global: " + ex.getMessage());
            if(RonahHttpServer.verbose) ex.printStackTrace(System.err);
        }
        counter.remove();
    }

    /**
     * Parse HTTP request.
     * @param in Socket Inputstream
     * @param out Sockets OutputStream
     * @throws IOException Exception
     */
    private void parseRequest(InputStream in, OutputStream out, InetSocketAddress sockAddr) throws IOException {

        HttpRequest request=null;
        StringBuilder line = new StringBuilder();

        int r;
        while((r=in.read())>-1){
            char c = (char)r;
            if(System.getProperty("ronah.debug")!=null) {
                System.out.print(c);
            }
            if(c=='\r') continue;
            if(c=='\n'){
                if(request==null) {
                    RonahHttpServer.logger.info(sockAddr + " " + line);
                    request = new HttpRequest(sockAddr,line.toString(),in,out);
                    line.setLength(0);
                    continue;
                }
                if(line.isEmpty()) break;
                int colon = line.indexOf(":");
                if (colon > 0) {
                    request.parseHeader(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
                }
                line = new StringBuilder();
            }else {
                line.append(c);
            }
        }

        if(request != null && ("POST".equals(request.getMethod())) &&
                request.getHeaders().get("Content-Length")!=null) {
            int len = Integer.parseInt(request.getHeader("Content-Length"));
            if (len < 0) throw new IOException("Negative Content-Length");
            byte[] buffer = in.readNBytes(len);
            if (buffer.length != len) throw new EOFException("Incomplete POST body");
            request.setPostData(buffer);
            String contentType = request.getHeader("Content-Type");
            if (ContentType.MULTIPART_FORM_DATA.equalsIgnoreCase(contentType)) {
                if (!(request.getContentType() instanceof MultipartContentType multipart)) {
                    throw new IOException("Missing multipart boundary");
                }
                request.setMultiParts(RawMultipartParser.parse(buffer, multipart));
            }
            if (ContentType.APPLICATION_X_WWW_FORM_URLENCODED.equalsIgnoreCase(contentType)) {
                String form = new String(buffer, StandardCharsets.UTF_8);
                String query = request.getQueryString();
                request.setQueryString(query == null || query.isEmpty() ? form : form + "&" + query);
            }
        }
        try {
            if(request!=null){
                Repository repo = Repository.getInstance();
                repo.serv(request);
            }
        }catch(Exception ex){
            if("true".equals(System.getProperty("ronah.debug"))) {
                ex.printStackTrace(System.out);
            }
            request.getResponse().error(ex.getMessage()).send();
        }
    }
}



















