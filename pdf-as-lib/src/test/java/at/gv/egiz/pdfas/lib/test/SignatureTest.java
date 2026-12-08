package at.gv.egiz.pdfas.lib.test;

import at.gv.egiz.pdfas.common.exceptions.PDFASError;
import at.gv.egiz.pdfas.lib.api.ByteArrayDataSource;
import at.gv.egiz.pdfas.lib.api.Configuration;
import at.gv.egiz.pdfas.lib.api.PdfAs;
import at.gv.egiz.pdfas.lib.api.PdfAsFactory;
import at.gv.egiz.pdfas.lib.api.StatusRequest;
import at.gv.egiz.pdfas.lib.impl.json.X509CertificateModule;
import at.gv.egiz.pdfas.lib.impl.verify.VerifyResultImpl;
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
        val result = new VerifyResultImpl();
        result.setSignerCertificate(certificate);
        val mapper = JsonMapper.builder().addModule(new X509CertificateModule()).build();

        Assert.assertEquals(certificate, mapper.readValue(mapper.writeValueAsString(result),
            VerifyResultImpl.class).getSignerCertificate());

        result.setSignerCertificate(null);
        Assert.assertNull(mapper.readValue(mapper.writeValueAsString(result),
            VerifyResultImpl.class).getSignerCertificate());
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
        Assert.assertEquals(expectedResult.getSignaturePosition().getPage(), result.getSignaturePosition().getPage());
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
