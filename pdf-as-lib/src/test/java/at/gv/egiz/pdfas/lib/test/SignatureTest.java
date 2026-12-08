package at.gv.egiz.pdfas.lib.test;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.lib.api.ByteArrayDataSource;
import at.gv.egiz.pdfas.lib.api.Configuration;
import at.gv.egiz.pdfas.lib.api.PdfAs;
import at.gv.egiz.pdfas.lib.api.PdfAsFactory;
import at.gv.egiz.pdfas.lib.api.StatusRequest;
import at.gv.egiz.pdfas.lib.impl.json.X509CertificateModule;
import at.gv.egiz.pdfas.lib.api.SignaturePosition;
import at.gv.egiz.pdfas.lib.api.verify.SignatureCheck;
import at.gv.egiz.pdfas.lib.api.verify.VerificationResult;
import at.gv.egiz.pdfas.lib.api.verify.SignatureVerificationResult;
import at.gv.egiz.pdfas.lib.impl.verify.SignatureInputData;
import at.gv.egiz.pdfas.lib.util.SignatureUtils;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.sigs.pades.PAdESSignerKeystore;
import lombok.val;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.junit.runners.BlockJUnit4ClassRunner;
import org.zeroturnaround.zip.ZipUtil;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.KeyStore;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Objects;

@RunWith(BlockJUnit4ClassRunner.class)
public class SignatureTest {

    @ClassRule
    public static TemporaryFolder tempFolder = new TemporaryFolder();
    static PdfAs pdfAs;
    static KeyStore keyStore;

    @BeforeClass
    public static void initialize() throws Exception {
        // unzip default config to temp dir
        val configDir = tempFolder.newFolder();
        ZipUtil.unpack(PdfAs.class.getResourceAsStream("/config/config.zip"), configDir);
        pdfAs = PdfAsFactory.createPdfAs(configDir);

        // load keystore
        keyStore = KeyStore.getInstance("PKCS12");
        keyStore.load(SignatureTest.class.getResourceAsStream("/test.p12"), "password".toCharArray());
    }

    private final static Map<String, ByteArrayDataSource> _inputPdfCache = new HashMap<>();
    public static ByteArrayDataSource getInputPdf(String filename) throws IOException {
        val normalizedName = filename.endsWith(".pdf") ? filename : (filename + ".pdf");
        var existing = _inputPdfCache.get(normalizedName);
        if (existing == null) {
            try (val stream = SignatureTest.class.getResourceAsStream("/data/" + normalizedName)) {
                existing = new ByteArrayDataSource(Objects.requireNonNull(stream).readAllBytes());
            }
            _inputPdfCache.put(normalizedName, existing);
        }
        return existing;
    }

    private final static Map<String, PAdESSignerKeystore> _keystoreSignerCache = new HashMap<>();
    public static PAdESSignerKeystore getKeystoreSigner(String keyAlias) throws PDFASError {
        var existing = _keystoreSignerCache.get(keyAlias);
        if (existing == null) {
            existing = new PAdESSignerKeystore(keyStore, keyAlias, "password");
            _keystoreSignerCache.put(keyAlias, existing);
        }
        return existing;
    }

    @Test
    public void configurationOverridesRoundTrip() {
        val source = pdfAs.getConfiguration();
        source.setValue("test.override", "saved");
        val overrides = source.exportOverrides();
        source.setValue("test.override", "changed");

        val localBase = pdfAs.getConfiguration();
        localBase.setValue("sig_obj.type.default", "local-profile");
        val localPdfAs = PdfAsFactory.createPdfAs(localBase);
        val restored = Configuration.restoreFromOverrides(localPdfAs, overrides);

        Assert.assertEquals("saved", restored.getValue("test.override"));
        Assert.assertEquals("local-profile", restored.getValue("sig_obj.type.default"));
        Assert.assertNull(localPdfAs.getConfiguration().getValue("test.override"));
    }

    @Test
    public void certificateJsonRoundTrip() throws Exception {
        val parameter = PdfAsFactory.createSignParameter(pdfAs.getConfiguration());
        val certificate = getKeystoreSigner("test-key").getCertificate(parameter);
        val result = new SignatureVerificationResult(false, null, null, null, null, false, certificate, null);
        val mapper = JsonMapper.builder().addModule(new X509CertificateModule()).build();

        Assert.assertEquals(certificate, mapper.readValue(mapper.writeValueAsString(result),
            SignatureVerificationResult.class).signerCertificate());

        val withoutCertificate = new SignatureVerificationResult(false, null, null, null, null, false, null, null);
        Assert.assertNull(mapper.readValue(mapper.writeValueAsString(withoutCertificate),
            SignatureVerificationResult.class).signerCertificate());
    }

    @Test
    public void verificationRecordsJsonRoundTrip() throws Exception {
        val mapper = JsonMapper.builder().addModule(new X509CertificateModule()).build();
        val certificate = getKeystoreSigner("test-key").getCertificate(
            PdfAsFactory.createSignParameter(pdfAs.getConfiguration()));
        val check = new SignatureCheck(99, "not checked");
        val error = new ErrorData("Verification detail", List.of("frame"), "PDFASError", 4711L);
        val signature = new SignatureVerificationResult(true, error, check, new SignatureCheck(0, "OK"),
            check, true, certificate, new int[] {0, 2, 4, 2});
        val original = new VerificationResult(new byte[] {0, 1, 2, 3, 4, 5}, List.of(signature, signature));
        val json = mapper.writeValueAsString(original);
        val tree = mapper.readTree(json);
        Assert.assertEquals(2, tree.size());
        Assert.assertTrue(tree.has("inputData"));
        Assert.assertEquals(2, tree.get("results").size());
        Assert.assertFalse(json.contains("signatureData"));
        Assert.assertFalse(json.contains("baseData"));
        val restored = mapper.readValue(json, VerificationResult.class);
        Assert.assertArrayEquals(original.inputData(), restored.inputData());
        Assert.assertEquals(2, restored.results().size());
        for (val result : restored.results()) {
            Assert.assertTrue(result.verificationDone());
            Assert.assertTrue(result.qualifiedCertificate());
            Assert.assertEquals(error, result.verificationError());
            Assert.assertEquals(check, result.certificateCheck());
            Assert.assertEquals(signature.valueCheckCode(), result.valueCheckCode());
            Assert.assertEquals(check, result.manifestCheckCode());
            Assert.assertEquals(certificate, result.signerCertificate());
            Assert.assertArrayEquals(signature.signedByteRanges(), result.signedByteRanges());
        }
        val position = new SignaturePosition(2, 10, 20, 30, 40);
        Assert.assertEquals(position, mapper.readValue(mapper.writeValueAsString(position), SignaturePosition.class));
    }

    @Test
    public void signatureInputJsonOmitsDerivedBytes() {
        val input = new SignatureInputData(new byte[] {0, 1, 2, 3, 4, 5}, new int[] {0, 2, 4, 2});
        Assert.assertArrayEquals(new byte[] {0, 1, 4, 5}, input.getSignatureInputBytes());
        val tree = JsonMapper.builder().build().valueToTree(input);
        Assert.assertEquals(2, tree.size());
        Assert.assertTrue(tree.has("baseData"));
        Assert.assertTrue(tree.has("signedByteRanges"));
        Assert.assertFalse(tree.has("signatureInputBytes"));
    }

    @Test
    public void signingStagesRoundTrip() throws Exception {
        val parameter = PdfAsFactory.createSignParameter(pdfAs.getConfiguration());
        parameter.setSignatureProfileId("SIGNATURBLOCK_SMALL_EN_NOTE");
        parameter.setTransactionId("snapshot-test");
        parameter.getConfiguration().setValue("test.override", "saved");
        val localBase = pdfAs.getConfiguration();
        localBase.setValue("test.node", "local");
        val localPdfAs = PdfAsFactory.createPdfAs(localBase);
        val signer = getKeystoreSigner("test-key");
        val certificate = signer.getCertificate(parameter);

        val original1 = pdfAs.startSign(parameter, getInputPdf("align.pdf"));
        val persisted1 = StatusRequest.persistToString(original1);
        parameter.setTransactionId("changed");
        parameter.getConfiguration().setValue("test.override", "changed");
        val stage1 = (StatusRequest.Stage1) StatusRequest.restoreFromString(localPdfAs, persisted1);
        Assert.assertEquals("snapshot-test", stage1.getSignParameter().getTransactionId());
        Assert.assertEquals("saved", stage1.getSignParameter().getConfiguration().getValue("test.override"));
        Assert.assertEquals("local", stage1.getSignParameter().getConfiguration().getValue("test.node"));

        val original2 = stage1.setCertificate(certificate, signer.getPDFFilter(), signer.getPDFSubFilter());
        val signature = signer.sign(original2.getSignatureData(), original2.getSignatureDataByteRange(),
            original2.getSignParameter(), original2.getRequestedSignature());
        Assert.assertEquals(certificate, SignatureUtils.verifySignature(signature, original2.getSignatureData()));
        val tamperedInput = original2.getSignatureData().clone();
        tamperedInput[0] ^= 1;
        val error = Assert.assertThrows(PDFASError.class,
            () -> SignatureUtils.verifySignature(signature, tamperedInput));
        Assert.assertEquals(PDFASError.ERROR_SIG_INVALID_BKU_SIG, error.getCode());
        val stage2 = (StatusRequest.Stage2) StatusRequest.restoreFromString(
            localPdfAs, StatusRequest.persistToString(original2));

        val expected = new ByteArrayOutputStream();
        val expectedResult = original2.setSignature(signature).finishSign(expected);
        val stage3 = (StatusRequest.Stage3) StatusRequest.restoreFromString(
            localPdfAs, StatusRequest.persistToString(stage2.setSignature(signature)));
        val output = new ByteArrayOutputStream();
        val result = stage3.finishSign(output);
        Assert.assertArrayEquals(expected.toByteArray(), output.toByteArray());
        Assert.assertEquals(certificate, result.getSignerCertificate());
        Assert.assertEquals(expectedResult.getSignaturePosition().page(), result.getSignaturePosition().page());
        Assert.assertEquals(expectedResult.getProcessInformations(), result.getProcessInformations());
    }

    @Test
    public void signatureTest() throws Exception {
        val inputPdf = getInputPdf("align.pdf");

        val param = PdfAsFactory.createSignParameter(pdfAs.getConfiguration());
        val plainSigner = getKeystoreSigner("test-key");
        param.setSignatureProfileId("SIGNATURBLOCK_SMALL_EN_NOTE");

        val outputStream1 = new ByteArrayOutputStream();
        pdfAs.sign(param, inputPdf, plainSigner, outputStream1);

        val outputStream2 = new ByteArrayOutputStream();
        val state1 = pdfAs.startSign(param, inputPdf);
        val state2 = state1.setCertificate(
            plainSigner.getCertificate(state1.getSignParameter()).getEncoded(),
            plainSigner.getPDFFilter(), plainSigner.getPDFSubFilter());
        val state3 = state2.setSignature(plainSigner.sign(
                        state2.getSignatureData(),
                        state2.getSignatureDataByteRange(),
                        state2.getSignParameter(),
                        state2.getRequestedSignature()));
        state3.finishSign(outputStream2);

        try (FileOutputStream fos = new FileOutputStream(tempFolder.newFile())) {
          fos.write(outputStream1.toByteArray());
        }
    }
}
