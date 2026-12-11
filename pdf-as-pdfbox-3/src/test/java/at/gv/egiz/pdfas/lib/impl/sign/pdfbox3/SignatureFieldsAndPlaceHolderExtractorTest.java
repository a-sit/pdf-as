package at.gv.egiz.pdfas.lib.impl.sign.pdfbox3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import at.gv.egiz.pdfas.lib.impl.pdfbox3.PDFBoxPlaceholderExtractor;
import lombok.SneakyThrows;
import lombok.NonNull;
import lombok.val;
import org.apache.commons.io.IOUtils;
import org.apache.pdfbox.Loader;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

import at.gv.egiz.pdfas.lib.impl.placeholder.SignaturePlaceholderData;

@RunWith(JUnit4.class)
public class SignatureFieldsAndPlaceHolderExtractorTest {

  @Test
  public void notSigned() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());
  }

  @Test
  public void signedOnce() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2_signed.pdf");
    Assert.assertEquals("Image8", result.getPlaceholderName());
  }

  @Test
  public void signedTwice() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2_signed_signed.pdf");
    Assert.assertEquals(null, result);
  }

  @Test
  public void signedThrice() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2_signed_signed_signed.pdf");
    Assert.assertEquals(null, result);
  }

  @Test
  public void noPlaceHolder() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("manySignFields.pdf");
    Assert.assertEquals(null, result);
  }

  @Test
  public void firstQrCodeOnUnsignedDoc() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());

  }

  @Test
  public void subsequentCalls() {
    SignaturePlaceholderData result = getNextSignaturePlaceHolder("new_qr_2_signed_signed_signed.pdf");
    Assert.assertEquals(null, result);

    result = getNextSignaturePlaceHolder("new_qr_2_signed.pdf");
    Assert.assertEquals("Image8", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2_signed.pdf");
    Assert.assertEquals("Image8", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2_signed_signed_signed.pdf");
    Assert.assertEquals(null, result);

    result = getNextSignaturePlaceHolder("new_qr_2-2.pdf");
    Assert.assertEquals("Image5", result.getPlaceholderName());

    result = getNextSignaturePlaceHolder("new_qr_2_signed.pdf");
    Assert.assertEquals("Image8", result.getPlaceholderName());
  }

  @Test
  public void notSignedAndNoFields() {
    List<String> result = getPlaceHolders("new_qr_2-2.pdf");

    List<String> expectedResult = new ArrayList<>();
    Assert.assertEquals(expectedResult, result);
  }

  @Test
  public void notSignedFields() {
    List<String> result = getPlaceHolders("manySignFields.pdf");

    List<String> expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_4", "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);
  }

  @Test
  public void signedOncePosition4FieldTest() {
    List<String> result = getPlaceHolders("manySignFields_signed4.pdf");

    List<String> expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);
  }

  @Test
  public void multipleCallsFieldTest() {
    List<String> result = getPlaceHolders("manySignFields_signed4.pdf");
    List<String> expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields_signed4.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_4", "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_4", "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields_signed4.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields_signed4.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

    result = getPlaceHolders("manySignFields.pdf");
    expectedResult = Arrays.asList("Signature_0", "Signature_1", "Signature_2", "Signature_3",
        "Signature_4", "Signature_5", "Signature_6", "Signature_7");
    Assert.assertEquals(expectedResult, result);

  }

  @SneakyThrows
  private static @NonNull List<String> getPlaceHolders(@NonNull String resourceName) {
    try (val doc = Loader.loadPDF(IOUtils.toByteArray(
        SignatureFieldsAndPlaceHolderExtractorTest.class.getResource("/" + resourceName)))) {
      return PDFBoxPlaceholderExtractor.findEmptySignatureFields(doc);
    }
  }

  @SneakyThrows
  public static SignaturePlaceholderData getNextSignaturePlaceHolder(@NonNull String resourceName) {
    try (val doc = Loader.loadPDF(IOUtils.toByteArray(
        SignatureFieldsAndPlaceHolderExtractorTest.class.getResource("/" + resourceName)))) {
      return PDFBoxPlaceholderExtractor.getNextUnusedSignaturePlaceholder(doc);
    }
  }
}
