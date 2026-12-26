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

import com.crazedout.ronah.annotation.*;
import com.crazedout.ronah.service.Service;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** A read-only view of the same public methods that Repository dispatches. */
final class APIIntrospector {
    record Argument(String name, String type, String kind, boolean namePresent) {}
    record Endpoint(String service, String owner, String name, String description,
                    String method, String path, String contentType, String response,
                    boolean enforceParams, boolean basicAuth, String realm,
                    List<Argument> arguments) {}

    private APIIntrospector() {}

    static List<Endpoint> discover(Class<?> service, String serviceName, String filter) {
        if (!Service.class.isAssignableFrom(service)) {
            throw new IllegalArgumentException("Expected a Ronah Service class");
        }
        Parent parent = service.getAnnotation(Parent.class);
        String prefix = parent == null ? "" : parent.path();
        if (prefix.endsWith("/")) prefix = prefix.substring(0, prefix.length() - 1);

        List<Endpoint> endpoints = new ArrayList<>();
        Method[] methods = service.getMethods();
        Arrays.sort(methods, Comparator.comparing(Method::toGenericString));
        for (Method method : methods) {
            if (method.isBridge() || method.isSynthetic()) continue;
            API api = method.getAnnotation(API.class);
            if (api == null) continue;
            List<Argument> arguments = arguments(method, api);
            GET get = method.getAnnotation(GET.class);
            if (get != null) {
                add(endpoints, service, serviceName, method, api, filter, prefix,
                    "GET", get.path(), get.ignoreParentPath(), get.acceptContentType(),
                    get.response(), get.enforceParams(), get.useBasicAuth(), get.basicAuthRealm(),
                    arguments);
            }
            POST post = method.getAnnotation(POST.class);
            if (post != null) {
                add(endpoints, service, serviceName, method, api, filter, prefix,
                    "POST", post.path(), post.ignoreParentPath(), post.acceptContentType(),
                    post.response(), post.enforceParams(), post.useBasicAuth(), post.basicAuthRealm(),
                    arguments);
            }
            OPTIONS options = method.getAnnotation(OPTIONS.class);
            if (options != null) {
                add(endpoints, service, serviceName, method, api, filter, prefix,
                    "OPTIONS", options.path(), options.ignoreParentPath(), "", "",
                    false, false, "", List.of());
            }
        }
        endpoints.sort(Comparator.comparing(Endpoint::path)
                .thenComparing(Endpoint::method).thenComparing(Endpoint::name));
        return List.copyOf(endpoints);
    }

    private static void add(List<Endpoint> result, Class<?> service, String serviceName,
                            Method method, API api, String filter, String prefix,
                            String verb, String path, boolean ignoreParent, String contentType,
                            String response, boolean enforce, boolean basicAuth, String realm,
                            List<Argument> arguments) {
        String fullPath = (ignoreParent ? "" : prefix) + path;
        if (fullPath.isEmpty()) fullPath = "/";
        if (filter != null && !filter.equals(path) && !filter.equals(fullPath)) return;
        String name = api.name();
        if (name.isBlank()) name = method.getName();
        result.add(new Endpoint(serviceName, service.getName(), name, api.description(),
                verb, fullPath, contentType, response, enforce, basicAuth, realm, arguments));
    }

    private static List<Argument> arguments(Method method, API api) {
        List<Argument> result = new ArrayList<>();
        List<String> suppressed = Arrays.asList(api.suppressParams());
        for (Parameter p : method.getParameters()) {
            // Repository binds only @Param; never skip a parameter by its position.
            if (!p.isAnnotationPresent(Param.class) || suppressed.contains(p.getName())) continue;
            Class<?> type = p.getType();
            String kind = switch (type.getName()) {
                case "java.lang.Integer" -> "integer";
                case "java.lang.Long" -> "long";
                case "java.lang.Float" -> "float";
                case "java.lang.Double" -> "double";
                case "org.json.JSONObject" -> "json-object";
                case "java.lang.String" -> "text";
                default -> "unsupported";
            };
            result.add(new Argument(p.getName(), type.getSimpleName(), kind, p.isNamePresent()));
        }
        return List.copyOf(result);
    }
}
