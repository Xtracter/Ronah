package com.crazedout.ronah;

import com.crazedout.ronah.annotation.*;
import com.crazedout.ronah.api.APIFactory;
import com.crazedout.ronah.auth.BasicAuthentication;
import com.crazedout.ronah.request.HttpRequest;
import com.crazedout.ronah.service.AutoRegisterService;

import java.util.Base64;
import java.util.concurrent.Executors;

/** Test-only service; do not register this in production. */
public final class ExplorerFixture {
    @Parent(path = "/v1/")
    public static class Prefixed extends AutoRegisterService {
        @API(name = "Fetch & \"inspect\" <script>alert(1)</script>", description = "GET parameters")
        @GET(path = "/echo", response = "text/plain", enforceParams = true)
        public void aGet(HttpRequest request, @Param String text, @Param Long count) {
            request.getResponse().ok("GET:" + text + "|" + count).send();
        }

        @API(name = "Post form")
        @POST(path = "/echo", acceptContentType = "application/x-www-form-urlencoded", response = "text/plain")
        public void bPost(HttpRequest request, @Param String text, @Param String optional) {
            request.getResponse().ok("POST:" + text + "|" + optional + "|" + request.getParameter("query")).send();
        }

        @API(name = "Path parameters")
        @GET(path = "/person/{name}/details/{age}", response = "text/plain")
        public void person(HttpRequest request, @Param String name, @Param Integer age) {
            request.getResponse().ok(name + "|" + age).send();
        }

        @API(name = "JSON echo")
        @POST(path = "/json", acceptContentType = "application/json", response = "application/json")
        public void json(HttpRequest request) {
            request.getResponse().ok(request.getPostData()).send();
        }

        @API(name = "Upload")
        @POST(path = "/upload", acceptContentType = "multipart/form-data", response = "text/plain")
        public void upload(HttpRequest request, @Param String label) {
            var file = request.getMultiParts().stream().filter(p -> p.isFile()).findFirst().orElseThrow();
            request.getResponse().ok(label + "|" + file.getFileName() + "|" + Base64.getEncoder().encodeToString(file.body)).send();
        }

        @API(name = "Protected")
        @GET(path = "/auth", response = "text/plain", useBasicAuth = true, basicAuthRealm = "fixture")
        public void auth(HttpRequest request) {
            request.getResponse().ok(request.getUser().getUserName()).send();
        }

        @API(name = "Unsafe response")
        @GET(path = "/unsafe", response = "text/html")
        public void unsafe(HttpRequest request) {
            request.getResponse().ok("<img src=x onerror=alert(1)><script>alert(1)</script>").send();
        }

        @API(name = "Header echo")
        @GET(path = "/headers", response = "text/plain")
        public void headers(HttpRequest request) {
            request.getResponse().ok(request.getHeader("X-Test") + "|" + request.getHeader("X-Empty")).send();
        }

        @API(name = "Binary")
        @GET(path = "/binary", response = "application/octet-stream")
        public void binary(HttpRequest request) {
            request.getResponse().ok(new byte[] {0, 1, (byte) 255, 13, 10}).send();
        }

        @API(name = "Options")
        @OPTIONS(path = "/echo")
        public void options(HttpRequest request) {
            request.getResponse().ok("OPTIONS").send();
        }

        @API(name = "Ignored parent", suppressParams = {"secret"})
        @GET(path = "/standalone", ignoreParentPath = true, response = "text/plain")
        public void standalone(HttpRequest request, @Param String secret) {
            request.getResponse().ok("standalone:" + secret).send();
        }

        @API(name = "Wait")
        @GET(path = "/wait", response = "text/plain")
        public void waitForRequest(HttpRequest request) throws InterruptedException {
            Thread.sleep(2000); request.getResponse().ok("complete").send();
        }
    }

    public static class Plain extends AutoRegisterService {
        @API(name = "Plain route")
        @GET(path = "/plain", response = "text/plain")
        public void plain(HttpRequest request) { request.getResponse().ok("plain").send(); }
    }

    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }

    public static void main(String[] args) throws Exception {
        String metadata = APIFactory.getHTML(Prefixed.class);
        require(metadata.contains("&lt;script&gt;") && !metadata.contains("<script>"), "escaped metadata");
        require(!metadata.contains("data-name=\"secret\""), "suppressed parameter");
        String filtered = APIFactory.getHTML(Prefixed.class, "/v1/echo");
        require(filtered.contains("data-method=\"GET\"") && filtered.contains("data-method=\"POST\"") &&
                filtered.contains("data-method=\"OPTIONS\""), "shared route filter");
        require(APIFactory.getHTML(Prefixed.class, "/nope").isEmpty(), "unknown route");
        var pool = Executors.newFixedThreadPool(8);
        try {
            var jobs = new java.util.ArrayList<java.util.concurrent.Future<String>>();
            for (int i = 0; i < 80; i++) jobs.add(pool.submit(() -> APIFactory.getHTML(Prefixed.class)));
            for (var job : jobs) require(metadata.equals(job.get()), "concurrent rendering");
        } finally { pool.shutdownNow(); }
        System.out.println("METADATA PASS");
        new Prefixed();
        new Plain();
        BasicAuthentication.addUser("fixture","local-test");
        var server = new RonahHttpServer();
        server.removeAdminService();
        server.start(Integer.parseInt(args.length == 0 ? "18781" : args[0]));
    }
}
