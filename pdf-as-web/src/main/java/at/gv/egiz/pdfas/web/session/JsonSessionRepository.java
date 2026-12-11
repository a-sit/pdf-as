package at.gv.egiz.pdfas.web.session;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import lombok.NonNull;
import lombok.Setter;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;

/** Shared JSON format and expiry semantics for both storage backends. */
public abstract class JsonSessionRepository implements SessionRepository<MapSession> {
    @Setter private Duration defaultMaxInactiveInterval = MapSession.DEFAULT_MAX_INACTIVE_INTERVAL;
    private final AtomicLong nextSessionCleanup = new AtomicLong();

    @Override
    public final @NonNull MapSession createSession() {
        maybeCleanupSessions();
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
        maybeCleanupSessions();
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
        maybeCleanupSessions();
        doUpdateSession(session.getId(), existingId, SessionJson.serialize(session), getExpiry(session));
    }

    private static long getExpiry(@NonNull MapSession session) {
        Duration interval = session.getMaxInactiveInterval();
        return interval.isNegative() || interval.isZero() ? Long.MAX_VALUE
            : session.getLastAccessedTime().plus(interval).toEpochMilli();
    }

    private void maybeCleanupSessions() {
        long next = nextSessionCleanup.get();
        long now = System.currentTimeMillis();
        if (now >= next && nextSessionCleanup.compareAndSet(next, now + 60_000)) {
            doCleanupSessions();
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
     * Deletes expired sessions, freeing memory.
     */
    protected abstract void doCleanupSessions();
}
