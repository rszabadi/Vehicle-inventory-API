package rszabadi.swiss;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

/**
 * Behind Caddy every request arrives from the proxy's address. The login limiter must use the
 * client address from X-Forwarded-For, otherwise one visitor's failed logins lock out everybody.
 * This runs against a real embedded server, because MockMvc skips the servlet container's proxy handling.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
        "app.admin.user=tester",
        "app.admin.password=correct-horse-battery" })
class ForwardedClientIpTest {

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private String csrfToken() throws Exception {
        http.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login")).build(),
                BodyHandlers.discarding());
        return ((CookieManager) http.cookieHandler().orElseThrow()).getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals("XSRF-TOKEN"))
                .findFirst().orElseThrow().getValue();
    }

    private String failedLoginRedirect(String clientIp) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/login"))
                .header("X-Forwarded-For", clientIp)
                .header("X-XSRF-TOKEN", csrfToken())
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("username=tester&password=wrong"))
                .build();
        return http.send(request, BodyHandlers.discarding()).headers().firstValue("Location").orElse("");
    }

    @Test
    void lockoutIsPerForwardedClientNotPerProxy() throws Exception {
        for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
            assertThat(failedLoginRedirect("203.0.113.7")).endsWith("/login?error");
        }

        assertThat(failedLoginRedirect("203.0.113.7")).endsWith("/login?locked");
        assertThat(failedLoginRedirect("203.0.113.8")).endsWith("/login?error");
    }
}
