package at.gv.egiz.pdfas.web.store;

import static org.junit.jupiter.api.Assertions.*;

import at.gv.egiz.pdfas.web.session.RequestStoreContractTest;
import lombok.NonNull;
import org.junit.jupiter.api.Test;

class InMemoryRequestStoreTest extends RequestStoreContractTest {
    @Override
    protected InMemoryRequestStore createStore() {
        return new InMemoryRequestStore();
    }

    @Test
    void creationRetriesWithAnotherIdAfterADuplicate() {
        var repository = new InMemoryRequestStore() {
            String rejectedId;

            @Override
            protected boolean doCreateSession(@NonNull String id, byte @NonNull[] json, long expires) {
                if (rejectedId == null) {
                    rejectedId = id;
                    return false;
                }
                return super.doCreateSession(id, json, expires);
            }
        };
        var session = repository.createSession();
        assertNotEquals(repository.rejectedId, session.getId());
        session.setAttribute("PDF_FILE_NAME", "created.pdf");
        repository.save(session);
        assertEquals("created.pdf", repository.findById(session.getId()).getAttribute("PDF_FILE_NAME"));
    }

}
