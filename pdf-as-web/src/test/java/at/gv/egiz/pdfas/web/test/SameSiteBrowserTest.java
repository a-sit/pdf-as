package at.gv.egiz.pdfas.web.test;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "server.ssl.enabled=true",
    "server.ssl.key-store=classpath:config/pdfas/test.p12",
    "server.ssl.key-store-type=PKCS12",
    "server.ssl.key-store-password=123456"
})
@Import(SameSiteBrowserTest.Flow.class)
class SameSiteBrowserTest {
    @LocalServerPort int port;
    @Autowired Flow flow;

    @BeforeAll
    static void configure() {
        System.setProperty("pdf-as-web.conf",
            Path.of("src/test/resources/config/pdfas/pdf-as-web.properties").toAbsolutePath().toString());
        System.setProperty("javax.net.ssl.trustStoreType", "JKS");
    }

    @Test
    void browserKeepsSessionAfterCrossSiteRedirectAndFormPost() throws Exception {
        String chrome = System.getenv("CHROME_BIN");
        if (chrome == null) {
            chrome = List.of("C:/Program Files/Google/Chrome/Application/chrome.exe",
                "/usr/bin/google-chrome", "/usr/bin/chromium",
                "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome")
                .stream().filter(path -> Files.isExecutable(Path.of(path))).findFirst()
                .orElseThrow(() -> new IllegalStateException("Install Chrome/Chromium or set CHROME_BIN for browser tests"));
        }
        var output = Files.createDirectories(Path.of("build/tmp/same-site-browser").toAbsolutePath());
        var profile = Files.createTempDirectory(output, "profile-");
        var html = output.resolve("result.html");
        var log = output.resolve("chrome.log");
        // A GET return also works with Lax; a cross-site POST exercises the actual cookie restriction.
        var browser = new ProcessBuilder(chrome, "--headless=new", "--no-sandbox", "--disable-gpu", "--ignore-certificate-errors",
            "--dump-dom", "--virtual-time-budget=10000", "--user-data-dir=" + profile,
            "https://localhost:" + port + "/cookie-flow/start")
            .redirectOutput(html.toFile()).redirectError(log.toFile()).start();
        try {
            assertTrue(browser.waitFor(40, TimeUnit.SECONDS), "Chrome timed out: " + log);
            assertEquals(0, browser.exitValue(), "Chrome failed: " + log);
            assertEquals(List.of("GET localhost", "GET 127.0.0.1", "POST localhost"), flow.visits);
            assertTrue(Files.readString(html).contains("SESSION_RESTORED"), () -> "Browser lost the session: " + html);
        } finally {
            browser.descendants().forEach(ProcessHandle::destroyForcibly);
            browser.destroyForcibly();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Flow {
        final List<String> visits = new CopyOnWriteArrayList<>();

        @Bean
        RouterFunction<ServerResponse> cookieFlow() {
            return RouterFunctions.route()
                .GET("/cookie-flow/start", request -> {
                    visits.add("GET " + request.uri().getHost());
                    request.session().setAttribute("PDF_FILE_NAME", "browser-marker");
                    return ServerResponse.seeOther(URI.create("https://127.0.0.1:"
                        + request.uri().getPort() + "/cookie-flow/away")).build();
                })
                .GET("/cookie-flow/away", request -> {
                    visits.add("GET " + request.uri().getHost());
                    return ServerResponse.ok().contentType(MediaType.TEXT_HTML).body("""
                        <form method="post" action="https://localhost:%d/cookie-flow/return"></form>
                        <script>document.forms[0].submit()</script>
                        """.formatted(request.uri().getPort()));
                })
                .POST("/cookie-flow/return", request -> {
                    visits.add("POST " + request.uri().getHost());
                    boolean restored = "browser-marker".equals(request.session().getAttribute("PDF_FILE_NAME"));
                    return ServerResponse.ok().contentType(MediaType.TEXT_HTML)
                        .body(restored ? "SESSION_RESTORED" : "SESSION_LOST");
                }).build();
        }
    }
}
