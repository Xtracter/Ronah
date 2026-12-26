"""Live HTTP tests against ExplorerFixture. Python standard library only."""
import base64
import hashlib
import http.client
import re
import sys
import urllib.parse

host = "127.0.0.1"
port = int(sys.argv[1]) if len(sys.argv) > 1 else 18781

def call(method, route, body=None, headers=None, status=200):
    connection = http.client.HTTPConnection(host, port, timeout=8)
    try:
        connection.request(method, route, body=body, headers=headers or {})
        response = connection.getresponse()
        data = response.read()
        assert response.status == status, (method, route, response.status, data[:500])
        return data, dict(response.getheaders())
    finally:
        connection.close()

page, headers = call("GET", "/api")
assert b"Ronah API Explorer" in page
assert b"&lt;script&gt;alert(1)&lt;/script&gt;" in page
for tag in (b"style", b"script"):
    content = re.search(rb"<"+tag+rb">(.*?)</"+tag+rb">",page,re.S).group(1).replace(b"\r\n",b"\n").replace(b"\r",b"\n")
    digest = base64.b64encode(hashlib.sha256(content).digest()).decode()
    assert "'sha256-"+digest+"'" in headers["Content-Security-Policy"]
assert "'unsafe-inline'" not in headers["Content-Security-Policy"]
assert headers["Cache-Control"] == "no-store"
filtered, _ = call("GET", "/api?path=%2Fv1%2Fecho")
assert filtered.count(b"<section hidden data-endpoint") == 3
empty, _ = call("GET", "/api?path=%2Fnot-found")
assert b"<section hidden data-endpoint" not in empty
query = urllib.parse.urlencode({"text":"a&+= café","count":9223372036854775807})
assert call("GET", "/v1/echo?"+query)[0].decode()=="GET:a&+= café|9223372036854775807"
assert call("POST", "/v1/echo?query=good", b"text=hello%3D%2B%26&optional=", {"content-type":"application/x-www-form-urlencoded"})[0]==b"POST:hello=+&||good"
assert call("POST", "/v1/echo", b"text=hello", {"Content-Type":"application/x-www-form-urlencoded"})[0]==b"POST:hello|null|null"
assert call("OPTIONS", "/v1/echo")[0]==b"OPTIONS"
assert call("GET", "/v1/person/Fred%20%2B%20Roos/details/55?name=wrong")[0].decode()=="Fred + Roos|55"
call("GET", "/v1/person/Fred/wrong/55", status=404)
assert call("GET", "/plain")[0]==b"plain"
assert call("GET", "/plain?")[0]==b"plain"
assert call("GET", "/standalone")[0]==b"standalone:null"
payload=b'{"id":9223372036854775807, "name":"test"}'
assert call("POST", "/v1/json", payload, {"Content-Type":"application/json"})[0]==payload
marker=b"RonahBoundary"
binary=bytes(range(256)) + b"\r\n--RonahBoundaryNOT-A-DELIMITER\r\n"
multipart=(b"--"+marker+b"\r\nContent-Disposition: form-data; name=\"label\"\r\n\r\nbinary\r\n--"+marker+
           b"\r\nContent-Disposition: form-data; name=\"uploadFile\"; filename=\"a=b;file.bin\"\r\nContent-Type: application/octet-stream\r\n\r\n"+
           binary+b"\r\n--"+marker+b"--\r\n")
assert call("POST", "/v1/upload",multipart,{"content-type":"multipart/form-data; boundary=\""+marker.decode()+"\""})[0]==b"binary|a=b;file.bin|"+base64.b64encode(binary)
call("GET", "/v1/auth", status=401)
auth="Basic "+base64.b64encode(b"fixture:local-test").decode()
assert call("GET", "/v1/auth",headers={"authorization":auth})[0]==b"fixture"
assert call("GET", "/v1/headers", headers={"X-Test":"a:b:c","X-Empty":""})[0]==b"a:b:c|"
assert call("GET", "/v1/binary")[0]==bytes([0,1,255,13,10])
assert call("GET", "/v1/unsafe")[0]==b"<img src=x onerror=alert(1)><script>alert(1)</script>"
print("HTTP PASS: CSP hashes, escaped metadata, filtering, verbs, URL encoding, blank and optional values, parent/ignore-parent paths, JSON raw bytes, multipart binary bytes, authentication, headers, binary and error responses.")
