package at.gv.egiz.pdfas.web.store;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.api.processing.DocumentToSign;
import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.api.processing.SignedDocument;
import at.gv.egiz.pdfas.common.exceptions.ErrorData;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import java.util.List;
import org.junit.jupiter.api.Test;

class InMemoryRequestStoreTest {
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
