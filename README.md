# Ronah API Explorer 2.0 — source overlay

A self-contained replacement for the existing Ronah `/api` development console,
based on Fredrik Roos's supplied Ronah 1.0-SNAPSHOT source. No frontend framework,
CDN, extra runtime dependency, or changes to the service annotation definitions.

## Install

This is a **source overlay**, not a new Maven project and not a compiled JAR.
Back up or create a Git branch in the existing Ronah repository. Copy these
directories over the corresponding directories in your project:

1. `src/main/java/com/crazedout/ronah/api/` — replace APIFactory.java and
   APIService.java, add APIIntrospector.java.
2. `src/main/resources/` — replace api_head.html and api_tail.html.
3. **Recommended companion compatibility fixes:** copy
   `companion/src/main/java/` over your project's `src/main/java/`.
   These are complete revised files, not a second API implementation. Review
   `companion/ronah-request-compatibility.patch` if you prefer a diff.
   Do not apply the patch as well as copying the revised files.

The API console runs without the companion overlay, but known Ronah routing,
query and multipart bugs will remain. To get the verified behavior, use both.

Example Windows CMD, from your existing Ronah repository (replace the path):

```bat
git switch -c api-explorer-2
xcopy /E /I /Y "C:\Downloads\Ronah-API-Explorer-2.0\src\main" "src\main"
xcopy /E /I /Y "C:\Downloads\Ronah-API-Explorer-2.0\companion\src\main\java" "src\main\java"
git diff --stat
git status
mvn clean package
```

On Linux, from the project root (replace the path):

```sh
git switch -c api-explorer-2
cp -R /path/to/Ronah-API-Explorer-2.0/src/main/. src/main/
cp -R /path/to/Ronah-API-Explorer-2.0/companion/src/main/java/. src/main/java/
git diff --stat
git status
mvn clean package
```

Keep your existing pom.xml and its `-parameters` compiler option. The user-
provided pom targets Java 17; the Explorer uses Java 17 language features and
no newer Java APIs. Compile all service implementations with `-parameters`.

Start Ronah as usual and open its actual server origin followed by `/api`.
For example: `http://localhost:8080/api`. Native TLS works on its HTTPS origin.

Existing direct links such as `/api?path=%2Findex` remain supported. Both an
annotation path and its full parent-prefixed path are accepted as filters;
a matching GET, POST and OPTIONS at the same path are all shown. No matches
produce an empty-state page instead of a NullPointerException. Parameterized
paths are filtered using their literal annotation template, not one concrete
URL. Only public methods marked `@API` and an HTTP annotation are exposed.
Inactive services are omitted.

## Features

- Search by endpoint/service name, description, HTTP method or path; actual
  service grouping; automatic light/dark theme and responsive layout.
- GET query inputs, route-template variables and extra URL-encoded query pairs.
- POST form-urlencoded, raw JSON, XML/text, multipart text and file fields,
  and raw binary file requests. The accepted content type is selected from the
  endpoint annotation (wildcard permits choosing a body mode).
- Type validation of Ronah's supported boxed numeric types and JSONObject
  parameters. Checkboxes distinguish absent optional fields from empty fields.
- JSON validation before sending; pretty printing preserves literal numbers,
  escapes and duplicate keys instead of serializing through JavaScript numbers.
- Basic/Bearer auth and custom headers; actual browser-session cookies stay
  in the browser. No credentials in localStorage or server-side proxy.
- Status, elapsed time, bytes received, response headers, pretty/raw JSON,
  plain text and original-byte response download, including binary.
- A 16 MiB response buffer cap and a 256 KiB text preview cap; oversized
  responses are explicitly marked. Complete responses can be downloaded
  even if their preview is limited. Response sizes refer to bytes received by
  Fetch after browser transfer decoding, not necessarily wire bytes.
- Timeout and cancellation stop browser waiting; they cannot roll back server
  work. Redirects are deliberately not followed; the browser may hide their
  status and destination.
- POSIX-shell cURL export for CurlDesk or a terminal. Authorization and common
  secret headers are omitted. Inspect other headers, URL and body for secrets.
  Uploaded files are represented by local path placeholders. Windows CMD uses
  different quoting; use CurlDesk's import or adapt the command for CMD.
- A strict hash-based Content-Security-Policy, no inline event handlers, no
  generated JavaScript, and response HTML is displayed as inert text.

Draft fields are kept only in the open page while switching endpoints. Explicit
passwords/tokens, custom headers and generated cURL commands are cleared on
switch; response data is dropped. Form/query/body drafts can themselves contain
secrets, so close the page when finished. No automatic requests are made.

## Architecture

- **APIIntrospector**: immutable records, reflection of public methods (consistent
  with Repository), filters only @Param, honors API.suppressParams, resolves
  @Parent unless ignoreParentPath, exposes Basic auth metadata.
- **APIFactory**: stateless escaped HTML attributes, UTF-8 resource loading,
  and CSP hash calculation. Existing getHTML(Class), getHTML(Class,String),
  parse(Class,String), getHead(Class) and getTail(Class) entry points preserved.
- **APIService**: stable page assembly, snapshots the existing registration list,
  skips inactive/APIService instances, sets no-store, CSP and nosniff headers.
- **api_head.html** / **api_tail.html**: static layout/styles and a single
  browser request engine, respectively. They must be deployed together.

## Why the companion compatibility fixes are recommended

The supplied server has several behaviors that prevent a reliable API tester.
These narrowly scoped changes are deliberately separate from the UI files.

| File | Change |
| --- | --- |
| Repository.java | Match GET and OPTIONS only to their actual verbs; stop after a handler has run; reset parent path for each service; look up the Parent annotation by type; validate all segments of a route template before committing path arguments; give captured path arguments priority over query/form data; consistently handle optional/required bound parameters and match multipart fields only once. |
| request/HttpRequest.java | Parse query string at the first question mark, decode names/values individually, preserve equals signs and empty values, keep path variables separate from URL query text, case-insensitive header lookup, parse Content-Type/charset/boundary. |
| HttpHandler.java | Split headers at the first colon (preserving colons/empty values), read complete POST bytes, UTF-8 form decoding and combine URL query with form fields (form values take precedence). |
| request/multipart/RawMultipartParser.java | Parse regular browser multipart messages by byte delimiters rather than converting uploads to Unicode strings. Preserve exact file contents. Reject incomplete delimiters and malformed headers. |
| request/multipart/MultipartPart.java | Preserve quoted disposition field values containing semicolons and equals signs; use parsed filename field. |

Route placeholders are complete segments, e.g. /person/{name}/details/{age};
the new matcher intentionally rejects extra/missing segments and wrong static
suffixes. More elaborate inline placeholders are not supported. Existing
non-template wildcard matching remains. Path captures are read using
getParameter/getPathParameter; getQueryString returns the URL/form query,
without injecting route captures. Review that if a service explicitly depends
on the old combined string.

No new HTTP verbs are implemented beyond GET, POST and OPTIONS, because the
supplied Ronah dispatcher supports these three. Raw body modes are suitable
for services reading HttpRequest.getPostData(); automatic @Param binding is
still limited to the binder's supported types (String, Integer, Long, Float,
Double and JSONObject). A raw JSON body is **not** turned into multiple typed
Java parameters by the Explorer. The existing JSON binder's JSONObject-first
behavior is preserved; server-side validation still matters. Unsupported Java
parameter types are flagged in the UI. Required-binding failures still use
Ronah's existing error response behavior; the patch does not redesign HTTP
error status handling.

This is not a server-wide security audit or rewrite. Registry/authentication
concurrency, global IP/CORS behavior, body-size limits, HTTP framing and
general-purpose multipart compliance beyond ordinary browser requests remain
outside the scope. The service list uses a local snapshot, but the
underlying mutable Repository has not been made fully concurrent.

## Deployment and authentication notes

The API Explorer intentionally sends only requests to its own origin through
the ordinary Ronah dispatcher. It does not bypass HTTP Basic authentication,
IP restrictions, endpoint authorization or other service checks. Browser
restrictions apply to cookies, Host, Content-Length and other restricted
headers. Charset/header behavior is determined by the browser and server.

Important: the existing Ronah APIService is automatically registered and
`/api` is not itself authenticated by default. It describes sensitive
endpoints, including admin endpoints if marked @API. Keep it restricted to
trusted development access, put it behind your own authenticated gateway,
or call `server.removeAPIService()` before starting a production listener.
Use HTTPS for non-loopback authentication. Existing Ronah debug mode can log
request headers and URL query values; turn it off when using real credentials.

CSP hashes are generated from the deployed resources, including normalized
line endings, so changing the static script/style files updates the policy
automatically. If an external reverse proxy adds its own CSP, both policies
must permit the static hashes; otherwise the JS/CSS may be blocked.
The APIService does not change application-wide CSP or auth policy.

## Verification & local tests

Completed in the assistant's environment:

- Compiled all supplied main Java sources plus modifications with JDK 21,
  `-source 17 -target 17 -parameters`. The external org.json dependency was
  unavailable and the configured Maven download was inaccessible; compilation
  used a **compile-only org.json substitute** in a private temporary directory.
  The substitute deliberately throws on invocation. It is not in this ZIP.
  The real org.json JSON-to-Java binding and complete Maven test suite are
  **not** verified. The live JSON echo fixture reads actual POST bytes.
- Concurrent metadata renders and filter/escaping/suppression assertions: PASS.
- Live Java Ronah fixture with real Repository, HTTP parser, response writer,
  Basic auth and multipart implementation: PASS. See tests/http-smoke.py.
- JavaScript syntax and dependency-free request logic tests: PASS.
- Chromium executable was unavailable; Playwright browser smoke was prepared
  but could not run here. Actual interactive rendering, browser clipboard,
  download UI, responsiveness and navigation still need local verification.
  This is therefore a source candidate, not a fully browser-certified release.

To run the smoke fixture using your actual dependencies (Windows CMD from
the amended project root; copy the `tests` folder there first):

```bat
mvn clean package
mkdir target\explorer-tests
javac -parameters -cp "target\Ronah-1.0-SNAPSHOT-jar-with-dependencies.jar" -d target\explorer-tests tests\ExplorerFixture.java
java -cp "target\explorer-tests;target\Ronah-1.0-SNAPSHOT-jar-with-dependencies.jar" com.crazedout.ronah.ExplorerFixture 18781
```

For Linux, use the same commands with forward slashes and `:` as the Java
classpath separator. In a separate terminal:

```bat
py -3 tests\http-smoke.py 18781
node tests\request-logic.cjs
```

The fixture removes the admin service, registers dedicated test endpoints and
uses a local fixture-only Basic auth account. It is not for deployment.
For the optional browser smoke test (requires Node.js and Playwright installed
for tests only):

```bat
npm install --no-save playwright
npx playwright install chromium
node tests\browser-smoke.cjs
```

The script uses localhost:18781 by default (`RONAH_URL` override). Set
`SCREENSHOT` and `MOBILE_SCREENSHOT` to local file paths on Windows, e.g.
`set SCREENSHOT=ronah-desktop.png` before running. Tests create screenshots
for visual verification. Verify GET/POST routing and the real @Param JSONObject
endpoint from MyRESTService as well. If you have locally modified dispatcher
or parser files, review and merge the companion diff rather than blindly
overwriting them.

License: GNU GPL v3, as in the supplied Ronah project. See LICENSE.
