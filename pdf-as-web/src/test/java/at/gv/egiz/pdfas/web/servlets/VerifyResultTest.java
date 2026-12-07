package at.gv.egiz.pdfas.web.servlets;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.exceptions.PdfAsException;
import at.gv.egiz.pdfas.lib.api.verify.VerifyResult;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureCheckImpl;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureInputData;
import at.gv.egiz.pdfas.lib.impl.verify.VerifyResultImpl;
import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper;
import at.gv.egiz.pdfas.web.helper.VerifyResultEncoder;
import at.gv.egiz.pdfas.web.helper.VerifyResultHTMLEncoder;
import at.gv.egiz.pdfas.web.helper.VerifyResultJSONEncoder;
import iaik.x509.X509Certificate;
import jakarta.servlet.Servlet;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class VerifyResultTest {
    @BeforeAll
    static void configure() {
        WebConfiguration.configure("src/test/resources/config/pdfas/pdf-as-web.properties");
    }

    @Test
    void preservesHtmlAndJsonReporting() throws Exception {
        var request = new MockHttpServletRequest();
        for (boolean processed : new boolean[] {true, false}) {
            var result = result(processed);
            var html = render(new VerifyResultHTMLEncoder(), result, request);
            var json = render(new VerifyResultJSONEncoder(), result, request);
            assertTrue(html.contains(processed ? "<td>YES</td>" : "<td>NO</td>"));
            assertTrue(json.contains("\"processed\":\"" + processed + "\""));
            if (processed) {
                assertTrue(html.contains("<td>Verification detail</td>"));
                assertTrue(json.contains("\"error\":\"Verification detail\""));
                assertTrue(json.contains("\"certCode\":\"99\""));
                assertTrue(json.contains("\"valueCode\":\"0\""));
                assertTrue(html.contains("(QC)"));
                assertTrue(html.contains(result.getSignerCertificate().getSubjectDN().getName()));
                assertTrue(json.contains(result.getSignerCertificate().getSubjectDN().getName()));
            } else {
                assertFalse(html.contains("Verification detail"));
                assertFalse(json.contains("Verification detail"));
            }
        }
    }

    @Test
    void preservesCertificateAndDocumentDownloads() throws Exception {
        var result = result(true);
        var request = new MockHttpServletRequest();
        request.setMethod("GET");
        request.setParameter("SIGID", "0");
        PdfAsHelper.setVerificationResult(request, List.of(result));
        var certificateResponse = new MockHttpServletResponse();
        Servlet certificateServlet = new PDFSignatureCertificateData();
        certificateServlet.service(request, certificateResponse);
        assertArrayEquals(result.getSignerCertificate().getEncoded(), certificateResponse.getContentAsByteArray());
        var documentResponse = new MockHttpServletResponse();
        Servlet documentServlet = new PDFSignatureData();
        documentServlet.service(request, documentResponse);
        assertArrayEquals(result.getSignatureData().getBaseData(), documentResponse.getContentAsByteArray());
        assertArrayEquals(new byte[] {0, 1, 4, 5}, result.getSignatureData().getSignatureInputBytes());
    }

    private static VerifyResultImpl result(boolean processed) throws Exception {
        var result = new VerifyResultImpl();
        result.setVerificationDone(processed);
        result.setQualifiedCertificate(true);
        result.setCertificateCheck(new SignatureCheckImpl(99, "not checked"));
        result.setValueCheckCode(new SignatureCheckImpl(processed ? 0 : 1, "value result"));
        result.setVerificationException(new PDFASError(4711, "Verification detail", new Exception("Original cause")));
        result.setSignatureData(new SignatureInputData(new byte[] {0, 1, 2, 3, 4, 5}, new int[] {0, 2, 4, 2}));
        try (var input = VerifyResultTest.class.getResourceAsStream("/qualified.cer")) {
            result.setSignerCertificate(new X509Certificate(input));
        }
        return result;
    }

    private static String render(VerifyResultEncoder encoder, VerifyResult result, MockHttpServletRequest request)
            throws Exception {
        var response = new MockHttpServletResponse();
        encoder.produce(request, response, List.of(result));
        return response.getContentAsString();
    }
}
