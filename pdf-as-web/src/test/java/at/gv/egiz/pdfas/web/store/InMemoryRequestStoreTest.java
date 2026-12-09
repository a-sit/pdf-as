package at.gv.egiz.pdfas.web.store;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.api.processing.DocumentToSign;
import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.processing.SignedDocument;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryRequestStoreTest {
    @Test
    void lateSaveCannotRestoreAnInvalidatedSession() {
        var repository = new InMemoryRequestStore();
        var session = repository.createSession();
        repository.save(session);
        var pendingRequest = repository.findById(session.getId());
        repository.deleteById(session.getId());
        assertThrows(IllegalStateException.class, () -> repository.save(pendingRequest));
        assertNull(repository.findById(session.getId()));
    }

    @Test
    void repeatedIdRotationRetiresEveryPreviousId() {
        var repository = new InMemoryRequestStore();
        var session = repository.createSession();
        repository.save(session);
        for (int i = 0; i < 3; i++) {
            String previous = session.getId();
            session.changeSessionId();
            repository.save(session);
            assertNull(repository.findById(previous));
        }
    }

    @Test
    void zeroTimeoutNeverExpires() {
        var repository = new InMemoryRequestStore();
        repository.setDefaultMaxInactiveInterval(Duration.ZERO);
        var session = repository.createSession();
        session.setLastAccessedTime(Instant.now().minusSeconds(3600));
        repository.save(session);
        assertNotNull(repository.findById(session.getId()));
    }

    @Test
    void snapshotsMutableAttributesAndPersistsEditsRemovalAndRotation() {
        IRequestStore repository = new InMemoryRequestStore();
        var session = repository.createSession();
        var request = new PdfasSignRequest();
        request.setRequestID("original");
        session.setAttribute("PDF_PROCESSING_REQUEST", request);
        repository.save(session);
        request.setRequestID("unsaved");
        var fetched = repository.findById(session.getId());
        PdfasSignRequest restored = fetched.getAttribute("PDF_PROCESSING_REQUEST");
        assertEquals("original", restored.getRequestID());
        restored.setRequestID("saved");
        repository.save(fetched);
        PdfasSignRequest saved = repository.findById(session.getId()).getAttribute("PDF_PROCESSING_REQUEST");
        assertEquals("saved", saved.getRequestID());
        String oldId = fetched.getId();
        fetched.changeSessionId();
        fetched.removeAttribute("PDF_PROCESSING_REQUEST");
        repository.save(fetched);
        assertNull(repository.findById(oldId));
        assertTrue(repository.findById(fetched.getId()).getAttributeNames().isEmpty());
        repository.deleteById(fetched.getId());
        assertNull(repository.findById(fetched.getId()));
    }

    @Test
    void expiresInactiveSessionsAndHonorsInfiniteTimeout() {
        IRequestStore repository = new InMemoryRequestStore();
        repository.setDefaultMaxInactiveInterval(Duration.ofMinutes(5));
        var session = repository.createSession();
        assertEquals(Duration.ofMinutes(5), session.getMaxInactiveInterval());
        session.setLastAccessedTime(Instant.now().minusSeconds(301));
        repository.save(session);
        assertNull(repository.findById(session.getId()));
        for (long seconds : new long[] {0, -1}) {
            var indefinite = repository.createSession();
            indefinite.setMaxInactiveInterval(Duration.ofSeconds(seconds));
            indefinite.setLastAccessedTime(Instant.now().minusSeconds(3600));
            repository.save(indefinite);
            assertNotNull(repository.findById(indefinite.getId()));
        }
    }

    @Test
    void signRequestRoundTrip() {
        IRequestStore store = new InMemoryRequestStore();
        var request = new PdfasSignRequest();
        request.setRequestID("request");
        var document = new DocumentToSign();
        document.setInputData(new byte[] {0, 1, 2});
        document.setFileName("Dokument ü.pdf");
        request.addDocumentToSign(document);
        var event = new StatisticEvent();
        event.setStart(123);
        event.setLogged(true);
        event.setError(new ErrorData("Fehler ü", List.of("frame"), "PDFASError", 4711L));

        var id = store.createNewStoreEntry(request, event);
        var restored = store.fetchStoreEntry(id);
        assertNotNull(restored);
        assertEquals(request, restored.getFirst());
        assertEquals(event, restored.getSecond());
        assertNull(store.fetchStoreEntry(id));
    }

    @Test
    void signResponseRoundTrip() {
        IRequestStore store = new InMemoryRequestStore();
        var document = SignedDocument.builder().outputData(new byte[] {0, 1, 2})
            .fileName("signed.pdf").signingTimestamp(123L).build();
        var response = PdfasSignResponse.builder().requestId("request").signedPdf(document).build();

        var id = store.createNewResponseEntry(response);
        assertEquals(response, store.fetchStoreResponse(id));
        assertNull(store.fetchStoreResponse(id));
    }
}
