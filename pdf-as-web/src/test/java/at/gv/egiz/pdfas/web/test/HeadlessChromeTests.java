package at.gv.egiz.pdfas.web.test;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.opentest4j.TestAbortedException;
import lombok.NonNull;
import org.openqa.selenium.By;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.RouterFunctions;
import org.springframework.web.servlet.function.ServerResponse;

import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter.SignatureVerificationLevel;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.DEFINED_PORT, properties = {
    "server.port=8443",
    "server.ssl.enabled=true",
    "server.ssl.key-store=classpath:config/pdfas/test.p12",
    "server.ssl.key-store-type=PKCS12",
    "server.ssl.key-store-password=123456"
})
@Import(HeadlessChromeTests.SigningClient.class)
class HeadlessChromeTests {
    private static final Path OUTPUT = Path.of("build/tmp/headless-chrome").toAbsolutePath();
    private static final String BASE_URL = "https://localhost:8443";
    private static final String PUBLIC_URL = System.getProperty("pdfas.test.publicUrl", "");

    private ChromeDriver browser;

    @BeforeAll
    static void configure() throws Exception {
        Files.createDirectories(OUTPUT);
        var properties = new Properties();
        try (var input = Files.newInputStream(Path.of("src/test/resources/config/pdfas/pdf-as-web.properties"))) {
            properties.load(input);
        }
        properties.remove("public.url");
        properties.remove("public.data.url");
        if (!PUBLIC_URL.isBlank()) properties.setProperty("public.data.url", PUBLIC_URL);
        // Keep browser tests on the reference environment, including the higher-priority override.
        String testBku = "https://hs-abnahme.a-trust.at/mobile/https-security-layer-request/default.aspx";
        properties.setProperty("bku.mobile.url", testBku);
        properties.setProperty("mobile.sign.url", testBku);
        var webConfig = OUTPUT.resolve("pdf-as-web.properties");
        try (var output = Files.newOutputStream(webConfig)) {
            properties.store(output, "Headless Chrome test configuration");
        }
        System.setProperty("pdf-as-web.conf", webConfig.toString());
        System.setProperty("javax.net.ssl.trustStoreType", "JKS");
    }

    @AfterEach
    void closeBrowser() {
        if (browser != null) browser.quit();
    }

    @Test
    @EnabledIfSystemProperty(named = "pdfas.test.publicUrl", matches = ".+")
    void remoteBkuSignsPdfThroughServerCallbacks() throws Exception {
        var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
        var probeUrl = URI.create(PUBLIC_URL + "/remote-bku/health");
        waitForTunnel(client, probeUrl);

        var options = new ChromeOptions();
        String chrome = System.getenv("CHROME_BIN");
        if (chrome != null) options.setBinary(chrome);
        options.addArguments("--headless=new", "--no-sandbox", "--disable-gpu", "--window-size=1280,1024");
        options.setAcceptInsecureCerts(true);
        browser = new ChromeDriver(options);
        try {
            browser.manage().timeouts().pageLoadTimeout(Duration.ofSeconds(60));
            var wait = new WebDriverWait(browser, Duration.ofSeconds(90));
            browser.get(BASE_URL + "/remote-bku/start");
            browser.findElement(By.name("pdf-file")).sendKeys(
                Path.of("src/test/resources/data/enc_own.pdf").toAbsolutePath().toString());
            browser.findElement(By.cssSelector("button[type=submit]")).click();
            wait.until(ExpectedConditions.visibilityOfElementLocated(By.id("handynummer")));
            assertEquals("hs-abnahme.a-trust.at", URI.create(browser.getCurrentUrl()).getHost());
            // Public, predefined reference identity XXXOtto XXXOttakringer (not production credentials):
            // https://www.id-austria.gv.at/de/developer/testen/vordefinierte-testidentit%C3%A4ten
            browser.findElement(By.id("handynummer")).sendKeys("SP-4444474922");
            browser.findElement(By.id("signaturpasswort")).sendKeys("8378pc5avg552p");
            browser.findElement(By.id("Button_Identification")).click();
            wait.until(driver -> URI.create(driver.getCurrentUrl()).getPath().startsWith("/remote-bku/complete")
                || URI.create(driver.getCurrentUrl()).getPath().startsWith("/remote-bku/error"));
            assertEquals("REMOTE_BKU_SIGNED", browser.findElement(By.tagName("body")).getText().trim());

            String pdfUrl = (String) browser.executeScript(
                "return decodeURIComponent(new URLSearchParams(location.search).get('pdfurl'))");
            var response = client.send(
                HttpRequest.newBuilder(URI.create(pdfUrl)).timeout(Duration.ofSeconds(30)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
            assumeFalse(isCloudflareFailure(response), "Signed PDF download failed: HTTP " + response.statusCode());
            assertEquals(200, response.statusCode());
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/pdf"));
            Files.write(OUTPUT.resolve("signed.pdf"), response.body());
            var results = PdfAsHelper.synchronousVerify(response.body(), -1,
                SignatureVerificationLevel.INTEGRITY_ONLY_VERIFICATION, Map.of()).results();
            assertEquals(1, results.size());
            var signature = results.get(0);
            assertTrue(signature.verificationDone(), () -> "Verification failed: " + signature.verificationError());
            assertEquals(0, signature.valueCheckCode().code(), "The remote signature must be cryptographically valid");
            assertTrue(signature.signerCertificate().getSubjectX500Principal().getName().contains("XXXOttakringer"),
                "The predefined test identity must have signed the PDF");
        } catch (Exception | AssertionError failure) {
            try {
                Files.writeString(OUTPUT.resolve("callback.html"), browser.getPageSource());
                Files.write(OUTPUT.resolve("callback.png"), browser.getScreenshotAs(OutputType.BYTES));
            } catch (Exception diagnosticFailure) {
                failure.addSuppressed(diagnosticFailure);
            }
            if (failure instanceof TestAbortedException
                || failure instanceof org.openqa.selenium.TimeoutException || failure instanceof IOException) {
                browser.get(BASE_URL + "/remote-bku/health");
                assertEquals("REMOTE_BKU_READY", browser.findElement(By.tagName("body")).getText().trim(),
                    "Local server must be healthy before blaming the tunnel");
                if (failure instanceof TestAbortedException) throw failure;
                try {
                    checkTunnel(client, probeUrl);
                } catch (TestAbortedException unavailable) {
                    unavailable.addSuppressed(failure);
                    throw unavailable;
                } catch (Exception | AssertionError probeFailure) {
                    failure.addSuppressed(probeFailure);
                }
            }
            throw failure;
        }
    }

    private static void waitForTunnel(HttpClient client, URI probeUrl) throws Exception {
        // Quick Tunnel DNS can lag edge registration; allow propagation before giving up.
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        while (true) {
            try {
                checkTunnel(client, probeUrl);
                return;
            } catch (TestAbortedException unavailable) {
                if (System.nanoTime() >= deadline) throw unavailable;
            }
            TimeUnit.SECONDS.sleep(1);
        }
    }

    private static void checkTunnel(HttpClient client, URI probeUrl) throws Exception {
        HttpResponse<String> response;
        try {
            response = client.send(HttpRequest.newBuilder(probeUrl).timeout(Duration.ofSeconds(10)).build(),
                HttpResponse.BodyHandlers.ofString());
        } catch (ConnectException | UnknownHostException | HttpTimeoutException unavailable) {
            throw new TestAbortedException("Cloudflare tunnel is unreachable", unavailable);
        }
        assumeFalse(isCloudflareFailure(response), "Cloudflare tunnel failed: HTTP " + response.statusCode());
        assertEquals(200, response.statusCode(), "Callback probe failed");
        assertEquals("REMOTE_BKU_READY", response.body(), "Callback probe reached an unexpected server");
    }

    private static boolean isCloudflareFailure(HttpResponse<?> response) {
        int status = response.statusCode();
        return response.headers().firstValue("cf-ray").isPresent()
            && (status == 429 || status >= 502 && status <= 504 || status >= 520 && status <= 530);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SigningClient {
        @Bean
        @NonNull RouterFunction<ServerResponse> signingClient() {
            return RouterFunctions.route()
                .GET("/remote-bku/health", request -> ServerResponse.ok().body("REMOTE_BKU_READY"))
                .GET("/remote-bku/start", request -> ServerResponse.ok().contentType(MediaType.TEXT_HTML).body("""
                        <form method="post" action="/Sign" enctype="multipart/form-data">
                          <input type="hidden" name="connector" value="mobilebku">
                          <input type="hidden" name="invoke-app-url" value="%1$s/remote-bku/complete">
                          <input type="hidden" name="invoke-app-error-url" value="%1$s/remote-bku/error">
                          <input type="file" name="pdf-file">
                          <button type="submit">Sign</button>
                        </form>
                        """.formatted(BASE_URL)))
                .GET("/remote-bku/complete", request -> ServerResponse.ok().body("REMOTE_BKU_SIGNED"))
                .GET("/remote-bku/error", request -> ServerResponse.ok().body("REMOTE_BKU_FAILED: " + request.params()))
                .build();
        }
    }
}
