package at.gv.egiz.pdfas.web.servlets;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.SignatureCheck;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureInputData;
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
                assertTrue(html.contains(result.signerCertificate().getSubjectDN().getName()));
                assertTrue(json.contains(result.signerCertificate().getSubjectDN().getName()));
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
        var inputData = new byte[] {0, 1, 2, 3, 4, 5};
        PdfAsHelper.setVerificationResult(request, new VerificationResult(inputData, List.of(result, result(false))));
        var certificateResponse = new MockHttpServletResponse();
        Servlet certificateServlet = new PDFSignatureCertificateData();
        certificateServlet.service(request, certificateResponse);
        assertArrayEquals(result.signerCertificate().getEncoded(), certificateResponse.getContentAsByteArray());
        var documentResponse = new MockHttpServletResponse();
        Servlet documentServlet = new PDFSignatureData();
        documentServlet.service(request, documentResponse);
        assertArrayEquals(inputData, documentResponse.getContentAsByteArray());
        request.setParameter("SIGID", "1");
        var secondDocumentResponse = new MockHttpServletResponse();
        documentServlet.service(request, secondDocumentResponse);
        assertArrayEquals(inputData, secondDocumentResponse.getContentAsByteArray());
        for (String invalidId : new String[] {"-1", "2"}) {
            request.setParameter("SIGID", invalidId);
            for (Servlet servlet : new Servlet[] {documentServlet, certificateServlet}) {
                var invalidResponse = new MockHttpServletResponse();
                servlet.service(request, invalidResponse);
                assertEquals(404, invalidResponse.getStatus());
            }
        }
        assertArrayEquals(new byte[] {0, 1, 4, 5},
            new SignatureInputData(inputData, result.signedByteRanges()).getSignatureInputBytes());
    }

    private static SignatureVerificationResult result(boolean processed) throws Exception {
        try (var input = VerifyResultTest.class.getResourceAsStream("/qualified.cer")) {
            return new SignatureVerificationResult(processed,
                ErrorData.from(new PDFASError(4711, "Verification detail", new Exception("Original cause")), false),
                new SignatureCheck(99, "not checked"), new SignatureCheck(processed ? 0 : 1, "value result"),
                null, true, new X509Certificate(input), new int[] {0, 2, 4, 2});
        }
    }

    private static String render(VerifyResultEncoder encoder, SignatureVerificationResult result, MockHttpServletRequest request)
            throws Exception {
        var response = new MockHttpServletResponse();
        encoder.produce(request, response, List.of(result));
        return response.getContentAsString();
    }
}
