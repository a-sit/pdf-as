package at.gv.egiz.pdfas.web.session;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import lombok.NonNull;
import org.springframework.session.MapSession;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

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
        var verification = verificationResult();
        session.setAttribute("VERIFICATION_RESULT", verification);
        for (String name : List.of("PDF_STATUS", "PDF_ERR_MESSAGE", "PDF_ERR_URL", "PDF_FILE_NAME",
                "PDF_INVOKE_URL", "PDF_INVOKE_TARGET", "SIGNATURE_DATA_HASH", "QR_CONT",
                "PDF_SESSION_" + SL20Constants.SL20_REQID)) {
            session.setAttribute(name, "value ä");
        }

        var json = SessionJson.serialize(session);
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
        assertArrayEquals(verification.inputData(), result.inputData());
        assertEquals(verification.results().size(), result.results().size());
        var expectedSignature = verification.results().get(0);
        var restoredSignature = result.results().get(0);
        assertEquals(expectedSignature.signerCertificate(), restoredSignature.signerCertificate());
        assertArrayEquals(expectedSignature.signedByteRanges(), restoredSignature.signedByteRanges());
    }

    @Test
    void rejectsMalformedCertificates() throws Exception {
        var session = new MapSession();
        session.setAttribute("VERIFICATION_RESULT", verificationResult());
        var json = SessionJson.serialize(session);
        var mapper = JsonMapper.builder().build();
        for (String invalidCertificate : List.of("{}", "\"invalid\"", "[1,2,3]")) {
            var invalid = mapper.readTree(json);
            ((ObjectNode) invalid.findParent("signerCertificate"))
                .set("signerCertificate", mapper.readTree(invalidCertificate));
            var malformed = mapper.writeValueAsBytes(invalid);
            assertThrows(RuntimeException.class, () -> SessionJson.deserialize(malformed));
        }
    }

    @Test
    void rejectsUnsupportedSessionAttributes() {
        var session = new MapSession();
        session.setAttribute("unknown", "value");
        assertThrows(RuntimeException.class, () -> SessionJson.serialize(session));
        session.removeAttribute("unknown");
        session.setAttribute("PDF_LOCALE", "de");
        assertThrows(RuntimeException.class, () -> SessionJson.serialize(session));
    }

    @Test
    void rejectsUnknownAttributesCoercionAndTrailingJson() {
        var session = new MapSession();
        session.setAttribute("PDF_FILE_NAME", "file.pdf");
        String valid = new String(SessionJson.serialize(session), StandardCharsets.UTF_8);
        for (String invalid : List.of(
                valid.replace("PDF_FILE_NAME", "unknown"),
                valid.replace("\"file.pdf\"", "123"),
                valid + " {}")) {
            var malformed = invalid.getBytes(StandardCharsets.UTF_8);
            assertThrows(RuntimeException.class, () -> SessionJson.deserialize(malformed), invalid);
        }
    }

    private @NonNull VerificationResult verificationResult() throws Exception {
        X509Certificate certificate;
        try (var input = getClass().getResourceAsStream("/qualified.cer")) {
            certificate = (X509Certificate) CertificateFactory.getInstance("X.509").generateCertificate(input);
        }
        var signature = new SignatureVerificationResult(true, null, null, null, null, true, certificate, new int[] {0, 3});
        return new VerificationResult(new byte[] {1, 2, 3}, List.of(signature));
    }
}
