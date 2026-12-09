package at.gv.egiz.pdfas.web.store;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.CoreSignParams;
import at.gv.egiz.pdfas.api.processing.DocumentToSign;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.processing.SignedDocument;
import at.gv.egiz.pdfas.api.ws.PDFASSignParameters.Connector;
import at.gv.egiz.pdfas.api.ws.PDFASVerificationResponse;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import lombok.SneakyThrows;
import lombok.val;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

public class DBRequestStoreTest {
  private static IRequestStore store;

  @BeforeAll
  @SneakyThrows
  public static void configureH2Hibernate() {
    String config = """
        pdfas.dir=.
        request.db.timeout=600

        hibernate.props.hibernate.dialect=org.hibernate.dialect.H2Dialect
        hibernate.props.hibernate.connection.driver_class=org.h2.Driver
        hibernate.props.hibernate.connection.url=jdbc:h2:mem:pdfaswebdbtest;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE
        hibernate.props.hibernate.connection.username=sa
        hibernate.props.hibernate.connection.password=
        hibernate.props.hibernate.connection.pool_size=1
        hibernate.props.hibernate.connection.autocommit=false
        hibernate.props.hibernate.show_sql=false
        """;

    WebConfiguration.configure(
        new ByteArrayInputStream(config.getBytes(StandardCharsets.UTF_8)));
    store = new DBRequestStore();
  }

  @Test
  void signRequestRoundTrip() {
    val request = new PdfasSignRequest();
    request.setRequestID("request");
    val parameters = new CoreSignParams();
    parameters.setConnector(Connector.MOBILEBKU);
    parameters.setOverrides(Map.of("key", "value"));
    request.setCoreParams(parameters);
    val document = new DocumentToSign();
    document.setInputData(new byte[] {0, 1, 2, 3});
    document.setFileName("Dokument ü.pdf");
    request.addDocumentToSign(document);

    val event = new StatisticEvent();
    event.setSource(StatisticEvent.Source.SOAP);
    event.setOperation(StatisticEvent.Operation.SIGN);
    event.setStatus(StatisticEvent.Status.OK);
    event.setDevice("mobile");
    event.setProfileId("SIGNATURBLOCK_DE_SMALL");
    event.setFilesize(4096);
    event.setTimestampNow();
    event.setStart(123);
    event.setEnd(456);
    event.setLogged(true);
    event.setError(new ErrorData("Fehler ü", List.of("frame"), "PDFASError", 4711L));

    val id = store.createNewStoreEntry(request, event);
    Assertions.assertNotNull(id);

    val fetchedPair = store.fetchStoreEntry(id);
    Assertions.assertNotNull(fetchedPair);

    Assertions.assertEquals(request, fetchedPair.getFirst());
    Assertions.assertEquals(event, fetchedPair.getSecond());

    Assertions.assertNull(store.fetchStoreEntry(id));
  }

  @Test
  void signResponseRoundTrip() {
    val verification = new PDFASVerificationResponse();
    verification.setSignerCertificate(new byte[] {4, 5, 6});
    verification.setCertificateCode(99);
    val document = SignedDocument.builder().outputData(new byte[] {0, 1, 2, 3})
        .fileName("signed.pdf").signingTimestamp(123L).signerCertificate("certificate")
        .verificationResponse(verification).build();
    val response = PdfasSignResponse.builder().requestId("request").transactionId("transaction")
        .signedPdf(document).signedPdf(document).build();

    val id = store.createNewResponseEntry(response);
    Assertions.assertNotNull(id);
    Assertions.assertEquals(response, store.fetchStoreResponse(id));
    Assertions.assertNull(store.fetchStoreResponse(id));
  }

  @Test
  void httpSessionsAreJsonSharedAcrossNodesAndSurviveRepositoryRestart() {
    val second = new DBRequestStore();
    val session = store.createSession();
    val request = new PdfasSignRequest();
    request.setRequestID("original");
    session.setAttribute("PDF_PROCESSING_REQUEST", request);
    store.save(session);
    request.setRequestID("unsaved");

    val restored = second.findById(session.getId());
    Assertions.assertNotNull(restored);
    PdfasSignRequest restoredRequest = restored.getAttribute("PDF_PROCESSING_REQUEST");
    Assertions.assertEquals("original", restoredRequest.getRequestID());
    restoredRequest.setRequestID("updated");
    second.save(restored);
    PdfasSignRequest updated = store.findById(session.getId()).getAttribute("PDF_PROCESSING_REQUEST");
    Assertions.assertEquals("updated", updated.getRequestID());
    restored.removeAttribute("PDF_PROCESSING_REQUEST");
    for (int i = 0; i < 3; i++) {
      val oldId = restored.getId();
      restored.changeSessionId();
      second.save(restored);
      Assertions.assertNull(store.findById(oldId));
    }
    Assertions.assertTrue(store.findById(restored.getId()).getAttributeNames().isEmpty());
    val pendingRequest = second.findById(restored.getId());
    store.deleteById(restored.getId());
    Assertions.assertThrows(IllegalStateException.class, () -> second.save(pendingRequest));
    Assertions.assertNull(second.findById(restored.getId()));
  }

  @Test
  void httpSessionsExpireAndKeepTheirOwnTimeout() {
    val session = store.createSession();
    Assertions.assertEquals(java.time.Duration.ofMinutes(30), session.getMaxInactiveInterval());
    session.setMaxInactiveInterval(java.time.Duration.ofSeconds(1));
    session.setLastAccessedTime(java.time.Instant.now().minusSeconds(2));
    store.save(session);
    Assertions.assertNull(store.findById(session.getId()));
    for (long seconds : new long[] {0, -1}) {
      val indefinite = store.createSession();
      indefinite.setMaxInactiveInterval(java.time.Duration.ofSeconds(seconds));
      indefinite.setLastAccessedTime(java.time.Instant.now().minusSeconds(3600));
      store.save(indefinite);
      Assertions.assertNotNull(store.findById(indefinite.getId()));
      store.deleteById(indefinite.getId());
    }
  }

}
