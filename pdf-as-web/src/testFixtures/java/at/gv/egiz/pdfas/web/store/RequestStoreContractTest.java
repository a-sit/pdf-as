package at.gv.egiz.pdfas.web.store;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import lombok.NonNull;

import at.gv.egiz.pdfas.api.processing.CoreSignParams;
import at.gv.egiz.pdfas.api.processing.DocumentToSign;
import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.processing.SignedDocument;
import at.gv.egiz.pdfas.api.ws.PDFASSignParameters.Connector;
import at.gv.egiz.pdfas.api.ws.PDFASVerificationResponse;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.pdfas.web.session.SessionJson;

/** Request-store and JSON session-repository contracts required of every backend. */
public abstract class RequestStoreContractTest {
    protected IRequestStore store;

    protected abstract @NonNull IRequestStore createStore();

    @BeforeEach
    protected void initializeStore() {
        store = createStore();
        store.setDefaultMaxInactiveInterval(Duration.ofMinutes(30));
    }

    @Test
    void sessionIdCollisionsNeverOverwriteSessions() {
        var first = store.createSession();
        first.setAttribute("PDF_FILE_NAME", "original.pdf");
        store.save(first);
        first.setAttribute("PDF_FILE_NAME", "replacement.pdf");
        assertFalse(store.doCreateSession(first.getId(), SessionJson.serialize(first), Long.MAX_VALUE));

        var second = store.createSession();
        second.setAttribute("PDF_FILE_NAME", "other.pdf");
        store.save(second);
        var firstId = first.getId();
        first.setId(second.getId());
        try {
            store.doUpdateSession(first.getId(), firstId, SessionJson.serialize(first), Long.MAX_VALUE);
        } catch (RuntimeException ignored) {
            // A conflicting update may be rejected or ignored.
        }
        var restoredFirst = store.findById(firstId);
        var restoredSecond = store.findById(second.getId());
        assertNotNull(restoredFirst);
        assertNotNull(restoredSecond);
        assertEquals("original.pdf", restoredFirst.getAttribute("PDF_FILE_NAME"));
        assertEquals("other.pdf", restoredSecond.getAttribute("PDF_FILE_NAME"));
        store.deleteById(firstId);
        store.deleteById(second.getId());
    }

    @Test
    void signRequestRoundTrip() {
        var request = new PdfasSignRequest();
        request.setRequestID("request");
        var parameters = new CoreSignParams();
        parameters.setConnector(Connector.MOBILEBKU);
        parameters.setOverrides(Map.of("key", "value"));
        request.setCoreParams(parameters);
        var document = new DocumentToSign();
        var data = new byte[100_000];
        new Random(0).nextBytes(data);
        document.setInputData(data);
        document.setFileName("Dokument ä 漢字 📄.pdf");
        request.addDocumentToSign(document);

        var event = new StatisticEvent();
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
        event.setError(new ErrorData("Fehler ä", List.of("frame"), "PDFASError", 4711L));

        var id = store.createNewStoreEntry(request, event);
        assertNotNull(id);
        var fetched = store.fetchStoreEntry(id);
        assertNotNull(fetched);
        assertEquals(request, fetched.getFirst());
        assertEquals(event, fetched.getSecond());
        assertNull(store.fetchStoreEntry(id));
    }

    @Test
    void signResponseRoundTrip() {
        var verification = new PDFASVerificationResponse();
        verification.setSignerCertificate(new byte[] {4, 5, 6});
        verification.setCertificateCode(99);
        var data = new byte[100_000];
        new Random(0).nextBytes(data);
        var document = SignedDocument.builder().outputData(data)
            .fileName("Signiert ä 漢字 📄.pdf").signingTimestamp(123L).signerCertificate("certificate")
            .verificationResponse(verification).build();
        var response = PdfasSignResponse.builder().requestId("request").transactionId("transaction")
            .signedPdf(document).signedPdf(document).build();

        var id = store.createNewResponseEntry(response);
        assertNotNull(id);
        assertEquals(response, store.fetchStoreResponse(id));
        assertNull(store.fetchStoreResponse(id));
    }

    @Test
    void snapshotsMutableAttributesAndPersistsEditsAndRemoval() {
        var session = store.createSession();
        var request = new PdfasSignRequest();
        request.setRequestID("original");
        session.setAttribute("PDF_PROCESSING_REQUEST", request);
        store.save(session);
        request.setRequestID("unsaved");

        var fetched = store.findById(session.getId());
        assertNotNull(fetched);
        PdfasSignRequest restored = fetched.getAttribute("PDF_PROCESSING_REQUEST");
        assertNotNull(restored);
        assertEquals("original", restored.getRequestID());
        restored.setRequestID("saved");
        store.save(fetched);
        var reloaded = store.findById(session.getId());
        assertNotNull(reloaded);
        PdfasSignRequest saved = reloaded.getAttribute("PDF_PROCESSING_REQUEST");
        assertNotNull(saved);
        assertEquals("saved", saved.getRequestID());

        reloaded.removeAttribute("PDF_PROCESSING_REQUEST");
        store.save(reloaded);
        var empty = store.findById(session.getId());
        assertNotNull(empty);
        assertTrue(empty.getAttributeNames().isEmpty());
    }

    @Test
    void repeatedIdRotationRetiresEveryPreviousId() {
        var session = store.createSession();
        session.setAttribute("PDF_FILE_NAME", "document.pdf");
        store.save(session);
        for (int i = 0; i < 3; i++) {
            String previous = session.getId();
            session.changeSessionId();
            store.save(session);
            assertNull(store.findById(previous));
            var restored = store.findById(session.getId());
            assertNotNull(restored);
            assertEquals("document.pdf", restored.getAttribute("PDF_FILE_NAME"));
        }
    }

    @Test
    void expiredSessionsCannotBeExtendedByStaleSaves() {
        var session = store.createSession();
        session.setMaxInactiveInterval(Duration.ofSeconds(1));
        session.setLastAccessedTime(Instant.now().minusSeconds(2));
        store.save(session);

        session.setLastAccessedTime(Instant.now());
        try {
            store.save(session);
        } catch (RuntimeException ignored) {
            // A stale save may be rejected or ignored.
        }
        assertNull(store.findById(session.getId()));
    }

    @Test
    void lateSaveCannotRestoreAnInvalidatedSession() {
        var session = store.createSession();
        store.save(session);
        var pendingRequest = store.findById(session.getId());
        assertNotNull(pendingRequest);
        store.deleteById(session.getId());
        try {
            store.save(pendingRequest);
        } catch (RuntimeException ignored) {
            // A stale save may be rejected or ignored.
        }
        assertNull(store.findById(session.getId()));
    }

    @Test
    void expiresInactiveSessionsAndHonorsInfiniteTimeout() {
        store.setDefaultMaxInactiveInterval(Duration.ofMinutes(5));
        var session = store.createSession();
        assertEquals(Duration.ofMinutes(5), session.getMaxInactiveInterval());
        session.setLastAccessedTime(Instant.now().minusSeconds(301));
        store.save(session);
        assertNull(store.findById(session.getId()));

        for (long seconds : new long[] {0, -1}) {
            var indefinite = store.createSession();
            indefinite.setMaxInactiveInterval(Duration.ofSeconds(seconds));
            indefinite.setLastAccessedTime(Instant.now().minusSeconds(3600));
            store.save(indefinite);
            assertNotNull(store.findById(indefinite.getId()));
        }
    }

    @Test
    void nonPositiveDefaultTimeoutNeverExpires() {
        for (long seconds : new long[] {0, -1}) {
            store.setDefaultMaxInactiveInterval(Duration.ofSeconds(seconds));
            var session = store.createSession();
            session.setLastAccessedTime(Instant.now().minusSeconds(3600));
            store.save(session);
            assertNotNull(store.findById(session.getId()));
        }
    }

    @Test
    void largeUnicodeSessionAttributesSurviveReload() {
        var session = store.createSession();
        var value = "Dokument ä 漢字 📄 ".repeat(10000);
        session.setAttribute("PDF_FILE_NAME", value);
        store.save(session);
        var restored = store.findById(session.getId());
        assertNotNull(restored);
        assertEquals(value, restored.getAttribute("PDF_FILE_NAME"));
    }
}
