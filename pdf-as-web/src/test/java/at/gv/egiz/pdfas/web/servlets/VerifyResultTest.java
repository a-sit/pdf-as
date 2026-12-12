package at.gv.egiz.pdfas.web.servlets;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.lib.api.ByteArrayDataSource;
import at.gv.egiz.pdfas.lib.api.PdfAsFactory;
import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.SignatureCheck;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.VerifyParameter.SignatureVerificationLevel;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureInputData;
import at.gv.egiz.pdfas.sigs.pades.PAdESSignerKeystore;
import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.helper.PdfAsHelper;
import at.gv.egiz.pdfas.web.helper.VerifyResultEncoder;
import at.gv.egiz.pdfas.web.helper.VerifyResultHTMLEncoder;
import at.gv.egiz.pdfas.web.helper.VerifyResultJSONEncoder;
import iaik.x509.X509Certificate;
import jakarta.servlet.Servlet;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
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

    @Test
    void downloadsTheRevisionCoveredByEachSignature() throws Exception {
        var pdfAs = PdfAsFactory.createPdfAs(new File("src/test/resources/config/pdfas"));
        var signer = new PAdESSignerKeystore("src/test/resources/config/pdfas/test.p12",
            "1", "123456", "123456", "PKCS12");
        var output = new ByteArrayOutputStream();
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(output);
        }
        byte[] document = output.toByteArray();
        var revisions = new ArrayList<byte[]>();
        for (int i = 0; i < 2; i++) {
            var parameter = PdfAsFactory.createSignParameter(pdfAs.getConfiguration());
            parameter.setSignatureProfileId("INVISIBLE");
            output.reset();
            pdfAs.sign(parameter, new ByteArrayDataSource(document), signer, output);
            document = output.toByteArray();
            revisions.add(document);
        }
        assertTrue(revisions.get(0).length < revisions.get(1).length);
        var verifyParameter = PdfAsFactory.createVerifyParameter(pdfAs.getConfiguration());
        verifyParameter.setWhichSignature(-1);
        verifyParameter.setSignatureVerificationLevel(SignatureVerificationLevel.INTEGRITY_ONLY_VERIFICATION);
        var verification = pdfAs.verify(verifyParameter, new ByteArrayDataSource(document));
        assertEquals(2, verification.results().size());

        var request = new MockHttpServletRequest("GET", "/signData");
        PdfAsHelper.setVerificationResult(request, verification);
        Servlet servlet = new PDFSignatureData();
        for (int i = 0; i < revisions.size(); i++) {
            request.setParameter("SIGID", Integer.toString(i));
            var response = new MockHttpServletResponse();
            servlet.service(request, response);
            assertEquals(200, response.getStatus());
            assertEquals("application/pdf", response.getContentType());
            byte[] downloaded = response.getContentAsByteArray();
            assertArrayEquals(revisions.get(i), downloaded);
            try (var pdf = Loader.loadPDF(downloaded)) {
                assertEquals(i + 1, pdf.getSignatureDictionaries().size());
            }
            var verified = pdfAs.verify(verifyParameter, new ByteArrayDataSource(downloaded));
            assertEquals(i + 1, verified.results().size());
            for (var signature : verified.results()) {
                assertTrue(signature.verificationDone());
                assertEquals(0, signature.valueCheckCode().code());
            }
        }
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
