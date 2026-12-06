package tech.xingyunqi.template.support;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JSON 请求的简写；每个实例使用独立的客户端 IP，使 IP 维度的限流互不影响。 */
public final class Api {

    private static final AtomicInteger CLIENTS = new AtomicInteger();

    private final MockMvcTester mvc;
    private final JsonMapper json;
    private final String ip;

    public Api(MockMvcTester mvc, JsonMapper json) {
        this.mvc = mvc;
        this.json = json;
        int n = CLIENTS.incrementAndGet();
        this.ip = "10." + (n >> 16 & 255) + "." + (n >> 8 & 255) + "." + (n & 255);
    }

    public MvcTestResult get(String path, @Nullable String token) {
        return mvc.get()
                .uri(path)
                .headers(headers -> auth(headers, token))
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .exchange();
    }

    public MvcTestResult post(String path, @Nullable Object body, @Nullable String token) {
        return send(mvc.post().uri(path), body, token);
    }

    public MvcTestResult put(String path, @Nullable Object body, @Nullable String token) {
        return send(mvc.put().uri(path), body, token);
    }

    public MvcTestResult send(String method, String path, @Nullable Object body, @Nullable String token) {
        return send(mvc.method(HttpMethod.valueOf(method)).uri(path), body, token);
    }

    public MvcTestResult delete(String path, @Nullable String token) {
        return send(mvc.delete().uri(path), null, token);
    }

    private MvcTestResult send(
            MockMvcTester.MockMvcRequestBuilder request, @Nullable Object body, @Nullable String token) {
        request.headers(headers -> auth(headers, token)).with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return request.exchange();
    }

    public MvcTestResult upload(
            String purpose, String filename, String contentType, byte[] content, @Nullable String token) {
        return mvc.post()
                .uri("/api/v1/files")
                .multipart()
                .file(new MockMultipartFile("file", filename, contentType, content))
                .param("purpose", purpose)
                .headers(headers -> auth(headers, token))
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .exchange();
    }

    public JsonNode body(MvcTestResult result) {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    public JsonNode data(MvcTestResult result) {
        return body(result).path("data");
    }

    public String text(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static void auth(HttpHeaders headers, @Nullable String token) {
        if (token != null) {
            headers.setBearerAuth(token);
        }
    }
}
