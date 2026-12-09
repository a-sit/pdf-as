package at.gv.egiz.pdfas.web.session;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.springframework.session.MapSession;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.ws.PDFASSignParameters.Connector;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter.SignatureVerificationLevel;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper.PDF_RESPONSE_MODES;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.sl20.utils.SL20Constants;

class SessionJsonTest {
    @Test
    void roundTripsAllAttributeTypesAndMetadata() throws Exception {
        var session = new MapSession();
        session.setCreationTime(Instant.parse("2026-01-01T00:00:00Z"));
        session.setLastAccessedTime(session.getCreationTime().plusSeconds(10));
        session.setMaxInactiveInterval(Duration.ofMinutes(12));
        session.setAttribute("PDF_PROCESSING_REQUEST", new PdfasSignRequest());
        session.setAttribute("PDF_SIGNING_RESULT", PdfasSignResponse.builder().requestId("request").build());
        session.setAttribute("PDF_STATISTICS", new StatisticEvent());
        session.setAttribute("PDF_SL_INTERACTIVE", Connector.MOBILEBKU);
        session.setAttribute("PDF_LOCALE", Locale.GERMAN);
        session.setAttribute("PDF_ERR_DATA", new ErrorData("error", List.of("frame"), "Exception", 1L));
        session.setAttribute("PDF_RESPONSE_MODE", PDF_RESPONSE_MODES.direct);
        session.setAttribute("PDF_VER_LEVEL", SignatureVerificationLevel.INTEGRITY_ONLY_VERIFICATION);
        X509Certificate certificate;
        try (var input = getClass().getResourceAsStream("/qualified.cer")) {
            certificate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(input);
        }
        var signature = new SignatureVerificationResult(true, null, null, null, null, true, certificate, new int[] {0, 3});
        session.setAttribute("VERIFICATION_RESULT", new VerificationResult(new byte[] {1, 2, 3}, List.of(signature)));
        for (String name : List.of("PDF_STATUS", "PDF_ERR_MESSAGE", "PDF_ERR_URL", "PDF_FILE_NAME",
                "PDF_INVOKE_URL", "PDF_INVOKE_TARGET", "SIGNATURE_DATA_HASH", "QR_CONT",
                "PDF_SESSION_" + SL20Constants.SL20_REQID)) {
            session.setAttribute(name, "value ä");
        }

        byte[] json = SessionJson.serialize(session);
        assertEquals('{', json[0]);
        assertFalse(new String(json, StandardCharsets.UTF_8).contains("@class"));
        var fetched = SessionJson.deserialize(json);
        assertEquals(session.getId(), fetched.getId());
        assertEquals(session.getCreationTime(), fetched.getCreationTime());
        assertEquals(session.getLastAccessedTime(), fetched.getLastAccessedTime());
        assertEquals(session.getMaxInactiveInterval(), fetched.getMaxInactiveInterval());
        assertEquals(session.getAttributeNames(), fetched.getAttributeNames());
        for (String name : session.getAttributeNames()) {
            if (!name.equals("VERIFICATION_RESULT")) {
                assertEquals((Object) session.getAttribute(name), fetched.getAttribute(name), name);
            }
        }
        VerificationResult result = fetched.getAttribute("VERIFICATION_RESULT");
        assertArrayEquals(new byte[] {1, 2, 3}, result.inputData());
        assertEquals(certificate, result.results().get(0).signerCertificate());
        assertArrayEquals(new int[] {0, 3}, result.results().get(0).signedByteRanges());
        String snapshot = new String(json, StandardCharsets.UTF_8);
        String encodedCertificate = "\"" + Base64.getEncoder().encodeToString(certificate.getEncoded()) + "\"";
        for (String invalidCertificate : List.of("{}", "\"invalid\"", Arrays.toString(certificate.getEncoded()))) {
            String invalid = snapshot.replace(encodedCertificate, invalidCertificate);
            assertNotEquals(snapshot, invalid);
            assertThrows(RuntimeException.class, () -> SessionJson.deserialize(invalid.getBytes(StandardCharsets.UTF_8)));
        }
    }

    @Test
    void rejectsUnknownNamesWrongTypesCoercionAndClassMetadata() {
        var session = new MapSession();
        session.setAttribute("unknown", "value");
        assertThrows(IllegalArgumentException.class, () -> SessionJson.serialize(session));
        session.removeAttribute("unknown");
        session.setAttribute("PDF_LOCALE", "de");
        assertThrows(IllegalArgumentException.class, () -> SessionJson.serialize(session));
        session.removeAttribute("PDF_LOCALE");
        session.setAttribute("PDF_FILE_NAME", "file.pdf");
        String valid = new String(SessionJson.serialize(session), StandardCharsets.UTF_8);
        for (String invalid : List.of(
                valid.replace("PDF_FILE_NAME", "unknown"),
                valid.replace("\"file.pdf\"", "123"),
                valid.replace("\"file.pdf\"", "{\"@class\":\"java.lang.Runtime\"}"),
                valid + " {}")) {
            assertThrows(RuntimeException.class, () -> SessionJson.deserialize(invalid.getBytes(StandardCharsets.UTF_8)), invalid);
        }
    }
}
