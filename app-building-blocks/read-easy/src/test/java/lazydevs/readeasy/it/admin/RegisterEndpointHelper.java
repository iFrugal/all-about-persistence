package lazydevs.readeasy.it.admin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

/** Shared HTTP helpers for the /read/register gating tests. */
final class RegisterEndpointHelper {

    static final String NEW_QUERY = "queries:\n  injected:\n    raw: '{\"nativeSQL\": \"SELECT 1 AS n\"}'\n";

    private RegisterEndpointHelper() {
    }

    static HttpResponse<String> register(int port, String namespace, String yaml) throws Exception {
        String b = "BOUND";
        String body = "--" + b + "\r\nContent-Disposition: form-data; name=\"namespace\"\r\n\r\n" + namespace
                + "\r\n--" + b + "\r\nContent-Disposition: form-data; name=\"registrationFile\"; filename=\"q.yaml\"\r\n"
                + "Content-Type: text/plain\r\n\r\n" + yaml + "\r\n--" + b + "--\r\n";
        return send(URI.create("http://localhost:" + port + "/read/register"), "multipart/form-data; boundary=" + b, body);
    }

    static HttpResponse<String> runList(int port, String queryId) throws Exception {
        return send(URI.create("http://localhost:" + port + "/read/list?queryId=" + queryId), "application/json", "{}");
    }

    private static HttpResponse<String> send(URI uri, String contentType, String body) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(uri).header("Content-Type", contentType)
                        .header("X-Tenant-Id", "t").POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
