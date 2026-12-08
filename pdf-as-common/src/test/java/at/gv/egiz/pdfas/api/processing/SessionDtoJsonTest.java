package at.gv.egiz.pdfas.api.processing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import at.gv.egiz.pdfas.api.ws.PDFASSignParameters.Connector;
import at.gv.egiz.pdfas.api.ws.PDFASVerificationResponse;
import at.gv.egiz.pdfas.api.ws.VerificationLevel;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class SessionDtoJsonTest {
    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    void signingRequestRoundTrip() {
        var parameters = new CoreSignParams();
        parameters.setTransactionId("transaction");
        parameters.setConnector(Connector.MOBILEBKU);
        parameters.setInvokeUrl("https://example.invalid/success");
        parameters.setInvokeTarget("_self");
        parameters.setInvokeErrorUrl("https://example.invalid/error");
        parameters.setKeyIdentifier("key");
        parameters.setPreprocessor(Map.of("preprocessor", "value"));
        parameters.setOverrides(Map.of("override", "value"));
        parameters.setSignatureBlockParameters(Map.of("subject", "Signer"));

        var document = new DocumentToSign();
        document.setInputData(new byte[] {0, 1, 2, 3});
        document.setFileName("document.pdf");
        document.setPosition("p:1;x:10;y:20;w:100");
        document.setQrCodeContent("QR content");
        document.setProfile("profile");
        document.setPlaceholderSearchEnabled(false);
        document.setPlaceHolderId("placeholder");

        var original = new PdfasSignRequest();
        original.setRequestID("request");
        original.setCoreParams(parameters);
        original.setVerificationLevel(VerificationLevel.INTEGRITY_ONLY);
        original.addDocumentToSign(document);

        var json = mapper.writeValueAsString(original);
        var restored = mapper.readValue(json, PdfasSignRequest.class);
        assertEquals(original, restored);
    }

    @Test
    void signingResponseRoundTrip() {
        var original = PdfasSignResponse.builder()
            .requestId("request")
            .transactionId("transaction")
            .signedPdf(signedDocument())
            .build();

        var json = mapper.writeValueAsString(original);
        var restored = mapper.readValue(json, PdfasSignResponse.class);
        assertEquals(original, restored);
    }

    @Test
    void signedDocumentRoundTrip() {
        var original = signedDocument();

        var json = mapper.writeValueAsString(original);
        var restored = mapper.readValue(json, SignedDocument.class);
        assertEquals(original, restored);
    }

    private static SignedDocument signedDocument() {
        var verification = new PDFASVerificationResponse();
        verification.setValueCode(0);
        verification.setCertificateCode(99);
        verification.setSignerCertificate(new byte[] {4, 5, 6});

        return SignedDocument.builder()
            .signingTimestamp(123456L)
            .outputData(new byte[] {0, 1, 2, 3})
            .fileName("signed.pdf")
            .signerCertificate("certificate")
            .verificationResponse(verification)
            .build();
    }
}
