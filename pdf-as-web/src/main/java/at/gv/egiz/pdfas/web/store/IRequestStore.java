/*******************************************************************************
 * <copyright> Copyright 2014 by E-Government Innovation Center EGIZ, Graz, Austria </copyright>
 * PDF-AS has been contracted by the E-Government Innovation Center EGIZ, a
 * joint initiative of the Federal Chancellery Austria and Graz University of
 * Technology.
 * 
 * Licensed under the EUPL, Version 1.1 or - as soon they will be approved by
 * the European Commission - subsequent versions of the EUPL (the "Licence");
 * You may not use this work except in compliance with the Licence.
 * You may obtain a copy of the Licence at:
 * http://www.osor.eu/eupl/
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the Licence is distributed on an "AS IS" basis,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the Licence for the specific language governing permissions and
 * limitations under the Licence.
 * 
 * This product combines work with different licenses. See the "NOTICE" text
 * file for details on the various modules and licenses.
 * The "NOTICE" text file is part of the distribution. Any derivative works
 * that you distribute must include a readable copy of the "NOTICE" text file.
 ******************************************************************************/
package at.gv.egiz.pdfas.web.store;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;

import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.pdfas.web.session.SessionJson;
import kotlin.Pair;
import lombok.NonNull;
import lombok.Setter;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Shared JSON format and expiry semantics for all storage backends. */
public abstract class IRequestStore implements SessionRepository<MapSession> {
    private record RequestEntry(@NonNull PdfasSignRequest request, @NonNull StatisticEvent event) { }

    /** JSON snapshots with explicit target types and no polymorphic class metadata. */
    private static final @NonNull JsonMapper REQUEST_JSON = JsonMapper.builder()
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .build();

    @Setter private @NonNull Duration defaultMaxInactiveInterval = MapSession.DEFAULT_MAX_INACTIVE_INTERVAL;
    private final @NonNull AtomicLong nextExpiredCleanup = new AtomicLong();

    public final String createNewStoreEntry(@NonNull PdfasSignRequest request, @NonNull StatisticEvent event) {
        maybeCleanupExpired();
        return doCreateRequest(REQUEST_JSON.writeValueAsBytes(new RequestEntry(request, event)));
    }

    /** Consumes the entry before decoding; malformed entries are not retained. */
    public final Pair<PdfasSignRequest, StatisticEvent> fetchStoreEntry(@NonNull String id) {
        maybeCleanupExpired();
        byte[] json = doFetchRequest(id);
        if (json == null) return null;
        var entry = REQUEST_JSON.readValue(json, RequestEntry.class);
        return new Pair<>(entry.request(), entry.event());
    }

    public final String createNewResponseEntry(@NonNull PdfasSignResponse response) {
        maybeCleanupExpired();
        return doCreateResponse(REQUEST_JSON.writeValueAsBytes(response));
    }

    /** Consumes the entry before decoding; malformed entries are not retained. */
    public final PdfasSignResponse fetchStoreResponse(@NonNull String id) {
        maybeCleanupExpired();
        byte[] response = doFetchResponse(id);
        return response == null ? null : REQUEST_JSON.readValue(response, PdfasSignResponse.class);
    }

    protected abstract String doCreateRequest(byte @NonNull[] json);
    protected abstract String doCreateResponse(byte @NonNull[] response);

    /** Removes and returns the raw request/event JSON, or {@code null} if absent. */
    protected abstract byte[] doFetchRequest(@NonNull String id);

    /** Removes and returns the raw response JSON, or {@code null} if absent. */
    protected abstract byte[] doFetchResponse(@NonNull String id);

    @Override
    public final @NonNull MapSession createSession() {
        maybeCleanupExpired();
        while (true) {
            MapSession session = new MapSession();
            session.setMaxInactiveInterval(defaultMaxInactiveInterval);
            // Reserve the ID so subsequent saves can only update an existing, non-invalidated session.
            if (doCreateSession(session.getId(), SessionJson.serialize(session), getExpiry(session))) {
                return withIdRotation(session);
            }
        }
    }

    @Override
    public final void save(@NonNull MapSession session) {
        updateSession(session, session.getId());
    }

    @Override
    public final void deleteById(@NonNull String id) {
        doDeleteSession(id);
    }

    @Override
    public final MapSession findById(@NonNull String id) {
        maybeCleanupExpired();
        byte[] json = doLoadSession(id);
        if (json == null) {
            return null;
        }
        MapSession session = SessionJson.deserialize(json);
        if (!session.getMaxInactiveInterval().isZero() && session.isExpired()) {
            deleteById(id);
            return null;
        }
        return withIdRotation(session);
    }

    // hook the session id generator to atomically replace the session id
    private @NonNull MapSession withIdRotation(@NonNull MapSession session) {
        session.setSessionIdGenerator(() -> {
            var rotated = new MapSession(session);
            rotated.changeSessionId();
            updateSession(rotated, session.getId());
            return rotated.getId();
        });
        return session;
    }

    private void updateSession(@NonNull MapSession session, @NonNull String existingId) {
        maybeCleanupExpired();
        doUpdateSession(session.getId(), existingId, SessionJson.serialize(session), getExpiry(session));
    }

    private static long getExpiry(@NonNull MapSession session) {
        Duration interval = session.getMaxInactiveInterval();
        return interval.isNegative() || interval.isZero() ? Long.MAX_VALUE
            : session.getLastAccessedTime().plus(interval).toEpochMilli();
    }

    private void maybeCleanupExpired() {
        long next = nextExpiredCleanup.get();
        long now = System.currentTimeMillis();
        if (now >= next && nextExpiredCleanup.compareAndSet(next, now + 60_000)) {
            doExpiredCleanup();
        }
    }

    /**
     * Loads an existing session from the store.
     * Returns {@code null} if the session does not exist.
     */
    protected abstract byte[] doLoadSession(@NonNull String id);

    /**
     * Inserts a session without replacing an existing entry.
     * Returns {@code true} on success, or {@code false} if the ID is already occupied.
     */
    protected abstract boolean doCreateSession(@NonNull String id, byte @NonNull[] json, long expires);

    /**
     * Atomically replaces the live session at {@code existingId}, optionally changing its ID.
     * Missing or expired sessions must be rejected, either silently or by throwing.
     */
    protected abstract void doUpdateSession(
        @NonNull String id, @NonNull String existingId, byte @NonNull[] json, long expires);

    /**
     * Deletes an existing session. If the session does not exist, this is silently ignored.
     */
    protected abstract void doDeleteSession(@NonNull String id);

    /**
     * Deletes expired sessions, requests and responses.
     * Normal store operations invoke this at most once per minute per instance.
     */
    protected abstract void doExpiredCleanup();
}
