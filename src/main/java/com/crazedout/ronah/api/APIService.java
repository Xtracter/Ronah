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

import com.crazedout.ronah.Repository;
import com.crazedout.ronah.annotation.GET;
import com.crazedout.ronah.request.HttpRequest;
import com.crazedout.ronah.service.AutoRegisterService;
import com.crazedout.ronah.service.Service;

public final class APIService extends AutoRegisterService {

    @Override
    public String getName() {
        return "APIService";
    }

    @GET(path = "/api", response = "text/html", enforceParams = false)
    public void getAPI(HttpRequest request) {
        String path = request.getParameter("path");
        String head = APIFactory.getHead(getClass());
        String tail = APIFactory.getTail(getClass());
        StringBuilder html = new StringBuilder(head);
        // Copy the current registration list; the registry itself remains owned by Ronah.
        Service[] services = Repository.getServices().toArray(Service[]::new);
        for (Service service : services) {
            if (service != null && !(service instanceof APIService) && service.isActive()) {
                html.append(APIFactory.render(service, path));
            }
        }
        html.append(tail);
        var response = request.getResponse();
        response.addHeader("Content-Security-Policy", APIFactory.contentSecurityPolicy(head, tail));
        response.addHeader("Cache-Control", "no-store");
        response.addHeader("Referrer-Policy", "no-referrer");
        response.addHeader("X-Content-Type-Options", "nosniff");
        response.ok(html.toString()).send();
    }
}
