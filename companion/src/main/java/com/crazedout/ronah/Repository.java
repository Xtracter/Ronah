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

import com.crazedout.ronah.annotation.*;
import com.crazedout.ronah.auth.User;
import com.crazedout.ronah.request.multipart.MultipartPart;
import com.crazedout.ronah.request.ContentType;
import com.crazedout.ronah.request.HttpRequest;
import com.crazedout.ronah.service.Service;
import com.crazedout.ronah.util.WildcardMatcher;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;

import static com.crazedout.ronah.auth.BasicAuthentication.authenticate;


/**
 * Class to handle Services and dispatch requests to correct Service,
 */

@SuppressWarnings("unused")
public final class Repository extends ArrayList<com.crazedout.ronah.service.Service> {

    private final static Logger logger = RonahHttpServer.logger;
    private static Repository instance;

    private Repository(){}

    public static Repository getInstance(){
        if(instance==null) instance = new Repository();
        return instance;
    }

    public static List<com.crazedout.ronah.service.Service> getServices(){
        return getInstance();
    }

    /**
     * This central function dispatches incoming calls to the correct Service's method.
     * @param request Request request.
     */
    void serv(HttpRequest request) {
        String errMess;
        boolean sent = false;
        Method catchAll=null;
        com.crazedout.ronah.service.Service catchService=null;
        for(com.crazedout.ronah.service.Service s : getInstance()){
            if(!s.isActive()) continue;
            String parentPath = "";
            Parent parent = s.getClass().getAnnotation(Parent.class);
            if(parent != null){
                parentPath = parent.path();
                if(parentPath.endsWith("/")) parentPath = parent.path().substring(0,parent.path().length()-1);
                if(!allowClientIP(request.getSocketAddress(),parent)) {
                    request.getResponse().forbidden().send();
                    return;
                }
                if(request.getHeader("Origin")!=null && parent.allowCORSOrigins().length>0){
                    request.getResponse().applyCORSHeaders(request,parent.allowCORSOrigins());
                }
            }
            Method[] methods = s.getClass().getMethods();
            Arrays.sort(methods, Comparator.comparing(Method::getName));
            for(Method m:methods) {
                try {
                    if(m.getAnnotationsByType(CatchAll.class).length>0){
                        catchAll = m;
                        catchService = s;
                        logger.info("Catch all: " + s.getClass().getName() + " " + m.getName());
                    }
                    if(parseMethods(s, request, m, parentPath)) {
                        sent = true;
                        break;
                    }
                }catch(IllegalAccessException|InvocationTargetException ex){
                    ex.printStackTrace(System.out);
                    String err = printToString(ex);
                    if("application/json".equals(request.getHeader("Content-Type"))){
                        err+="\napplication/json method should only have HttpRequest and JSONObject as parameters.";
                    }
                    request.getResponse().error(err).send();
                    sent=true;
                    break;
                }
            }
            if(sent) break;
        }
        if(!sent){
            try {
                if (catchAll != null) catchAll.invoke(catchService, request);
                else request.getResponse().notFound().send();
            }catch(IllegalAccessException | InvocationTargetException ex){
                ex.printStackTrace(System.out);
            }
        }
    }

    boolean allowClientIP(InetSocketAddress sockAddr, Parent p){
        if(p.allowClientIP().length==0) return true;
        for(String s:p.allowClientIP()){
            String[] split = sockAddr.toString().split(":");
            if(WildcardMatcher.matches(split[0].substring(1),s)) return true;
        }
        return false;
    }

    String printToString(Exception ex)  {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        final String utf8 = StandardCharsets.UTF_8.name();
        try (PrintStream ps = new PrintStream(baos, true)) {
            ex.printStackTrace(ps);
        }
        return baos.toString();
    }

    /**
     * Parses methods an invokes.
     * @param s Service
     * @param request Request
     * @param method Http Method
     * @param parentPath String request path
     * @return boolean invoked or not.
     * @throws InvocationTargetException Exception
     * @throws IllegalAccessException Exception
     */
    boolean parseMethods( com.crazedout.ronah.service.Service s, HttpRequest request, Method method, String parentPath)
    throws InvocationTargetException, IllegalAccessException {
        boolean sent=false;
         for(Annotation an: method.getDeclaredAnnotations()) {
             if((an instanceof OPTIONS o) && "OPTIONS".equals(request.getMethod()) && pathEquals(request, o.path(), parentPath, o.ignoreParentPath())) {
                 handleOptions(s,request,o,method);
                 sent=true;
             }else if((an instanceof GET g) && "GET".equals(request.getMethod()) && pathEquals(request, g.path(), parentPath,g.ignoreParentPath())) {
                 handleGET(s,request,g,method);
                 sent = true;
             }else if ((an instanceof POST p) &&
                     "POST".equals(request.getMethod()) &&
                     pathEquals(request, p.path(), parentPath,
                             p.ignoreParentPath())) {
                 handlePOST(s,request,p,method);
                 sent=true;
             }
             if(sent) break;
         }
         // TODO: Really bad pattern with boolean return here. Fix it soon.
        return sent;
    }

    void handlePOST(com.crazedout.ronah.service.Service s,HttpRequest request,POST p, Method method)
            throws InvocationTargetException, IllegalAccessException{

        if (p.useBasicAuth()) {
            User user = authenticate(request);

            if (user == null) {
                request.getResponse().auth(p.basicAuthRealm()).send();
                return;
            }
            request.setUser(user);
        }
        request.getResponse().setContentType(p.response());
        Parameter[] params = method.getParameters();
        List<Object> args = new ArrayList<>();
        args.add(request);
        String contentType = request.getHeader("Content-Type");
        for (Parameter pa : params) {
            if (!pa.isAnnotationPresent(Param.class)) continue;
            String value = request.getPathParameter(pa.getName());
            if (value == null && ContentType.APPLICATION_X_WWW_FORM_URLENCODED.equals(contentType)) {
                value = request.getParameter(pa.getName());
            } else if (value == null && ContentType.APPLICATION_JSON.equals(contentType)) {
                JSONObject object = getJSONObject(args);
                if (object == null) {
                    if (request.getPostData() != null) {
                        value = new String(request.getPostData(), StandardCharsets.UTF_8);
                    }
                } else {
                    try {
                        value = object.getString(pa.getName());
                    } catch (JSONException ex) {
                        // Required/optional handling is centralized below.
                    }
                }
            } else if (value == null && ContentType.MULTIPART_FORM_DATA.equals(contentType)) {
                if (request.getMultiParts() != null) {
                    for (MultipartPart part : request.getMultiParts()) {
                        if (pa.getName().equalsIgnoreCase(part.fields.get("name"))) {
                            value = new String(part.body, StandardCharsets.UTF_8);
                            break;
                        }
                    }
                }
            }
            bindParameter(args, pa, value, p.enforceParams());
        }
        if(System.getProperty("ronah.debug")!=null){
            System.out.println(args.size() + " " + method.getParameterCount());
        }

        logger.info("Invoking method: " + method.getName() + " " + args.size() + " " + method.getParameterCount());
        method.invoke(s, args.toArray());
    }

    void handleOptions(com.crazedout.ronah.service.Service s, HttpRequest request, OPTIONS o, Method method) throws
    InvocationTargetException, IllegalAccessException{
        method.invoke(s,request);
    }

    void handleGET(com.crazedout.ronah.service.Service s, HttpRequest request, GET g, Method method) throws
            InvocationTargetException, IllegalAccessException {

        if (g.useBasicAuth()) {
            User user = authenticate(request);

            if (user == null) {
                request.getResponse().auth(g.basicAuthRealm()).send();
                return;
            }

            request.setUser(user);
        }
        request.getResponse().setContentType(g.response());
        Parameter[] params = method.getParameters();
        List<Object> args = new ArrayList<>();
        args.add(request);
        for (Parameter p : params) {
            if (p.isAnnotationPresent(Param.class)) {
                bindParameter(args, p, request.getParameter(p.getName()), g.enforceParams());
            }
        }

        logger.info("Invoking method: " + method.getName());
        method.invoke(s, args.toArray());
    }

    private void bindParameter(List<Object> args, Parameter parameter, String value, boolean required) {
        if (value != null) {
            addParameterByClass(args, value, parameter.getType());
        } else if (required || parameter.getType().isPrimitive()) {
            throw new IllegalArgumentException("Missing required parameter: " + parameter.getName());
        } else {
            args.add(null);
        }
    }

    JSONObject getJSONObject(List<Object> args){
        for(Object o:args){
            if(o instanceof JSONObject) return (JSONObject) o;
        }
        return null;
    }

    /**
     * Sets the correct type of parameter.
     * @param args List parameters args
     * @param value String value as string
     * @param type Class the type of parameter to be set.
     */
    private void addParameterByClass(List<Object> args, String value, Class<?> type){
        if(value!=null) {
            if (type == Integer.class) args.add(Integer.parseInt(value));
            else if (type == Double.class) args.add(Double.parseDouble(value));
            else if (type == Float.class) args.add(Float.parseFloat(value));
            else if (type == Long.class) args.add(Long.parseLong(value));
            else if (type == JSONObject.class) {args.add(new JSONObject(value));} else args.add(value);
        }
    }

    /**
     * Checks if a requests content type is allowed by the Service method.
     * @param request Request request
     * @param p Annotation POST
     * @return boolean true/false
     */
    private boolean allowContentType(HttpRequest request, POST p){
        return "*".equals(p.acceptContentType()) ||
                request.getHeaders().get("Content-Type").equals(p.acceptContentType());
    }

    /**
     * Checks if the path of the request matches the annotations path.
     * @param request Request HTTP request.
     * @param path String path
     * @return boolean true/false.
     */
    private boolean pathEquals(HttpRequest request, String path, String parentPath, boolean ignoreParentPath){

        String actual = normalizePath(request.getPath());
        String pattern = normalizePath((ignoreParentPath ? "" : parentPath) + path);
        if (!pattern.contains("{")) {
            return WildcardMatcher.matches(actual, pattern) || (actual + "*/").equals(pattern);
        }
        // A placeholder represents exactly one complete path segment.
        String[] wanted = pattern.split("/", -1);
        String[] received = actual.split("/", -1);
        if (wanted.length != received.length) return false;
        Map<String, String> captures = new LinkedHashMap<>();
        for (int i = 0; i < wanted.length; i++) {
            String segment = wanted[i];
            if (segment.matches("\\{[^{}]+}")) {
                if (received[i].isEmpty()) return false;
                String name = segment.substring(1, segment.length() - 1);
                String value;
                try {
                    // URLDecoder is form-oriented: preserve a literal '+' in a path.
                    value = URLDecoder.decode(received[i].replace("+", "%2B"), StandardCharsets.UTF_8);
                } catch (IllegalArgumentException ex) {
                    return false;
                }
                String previous = captures.putIfAbsent(name, value);
                if (previous != null && !previous.equals(value)) return false;
            } else if (!WildcardMatcher.matches(received[i], segment)) {
                return false;
            }
        }
        captures.forEach(request::addPathParameter);
        return true;
    }

    private static String normalizePath(String path) {
        if (path.isEmpty()) return "/";
        return path.endsWith("/") ? path : path + "/";
    }

    /** Retained for package-level callers; only commits a complete match. */
    void parsePathParams(HttpRequest request, String annotPath, String reqPath) {
        if (request.getPath().equals(reqPath)) pathEquals(request, annotPath, "", true);
    }

    /**
     * Gets a Service by its path.
     * @param path String path
     * @return Service or null if not found.
     */
    public Service getServiceByPath(String path){
        for(Service s:this){
            Method[] methods = s.getClass().getMethods();
            for(Method m:methods){
                for(GET g:m.getAnnotationsByType(GET.class)){
                    if(g.path().equals(path)) return s;
                }
                for(POST p:m.getAnnotationsByType(POST.class)){
                    if(p.path().equals(path)) return s;
                }
            }
        }
        return null;
    }

    /**
     * Gets a Service by its name.
     * @param name String name
     * @return Service or null if not found.
     */
    public Service getServiceByName(String name){
        for(Service s:this){
            if(s.getName().replace(" ","_").equals(name.replace(" ","_"))) return s;
        }
        return null;
    }

    /**
     * Gets the number of Services registered.
     * @return int size.
     */
    public static int getSize(){
        return getInstance().size();
    }

    /**
     * Add Service. Only one of a kind can be registered.
     * @param service Service
     */
    public static void addService(com.crazedout.ronah.service.Service service){
        if(!getInstance().contains(service)) {
            getInstance().add(service);
        }
    }

    /**
     * remove Service.
     * @param service Service
     */
    public static void removeService(com.crazedout.ronah.service.Service service){
        getInstance().remove(service);
    }

    /**
     * Remove all services.
     */
    public static void removeAll(){
        getInstance().clear();
    }

}
