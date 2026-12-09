package at.gv.egiz.pdfas.web.session;

import java.time.Duration;
import java.util.UUID;

import lombok.Setter;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;

/** Shared JSON format and expiry semantics for both storage backends. */
public abstract class JsonSessionRepository implements SessionRepository<MapSession> {
    @Setter private Duration defaultMaxInactiveInterval = Duration.ofMinutes(30);

    @Override
    public MapSession createSession() {
        MapSession session = new MapSession();
        session.setMaxInactiveInterval(defaultMaxInactiveInterval);
        // Reserve the ID so subsequent saves can only update an existing, non-invalidated session.
        persist(session, null);
        return withIdRotation(session);
    }

    @Override
    public void save(MapSession session) {
        // shortcut: saves replace the full snapshot; merge attribute deltas if overlapping requests must preserve separate edits.
        persist(session, session.getId());
    }

    @Override
    public MapSession findById(String id) {
        byte[] json = load(id);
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

    private MapSession withIdRotation(MapSession session) {
        session.setSessionIdGenerator(() -> {
            var rotated = new MapSession(session);
            rotated.setId(UUID.randomUUID().toString());
            persist(rotated, session.getId());
            return rotated.getId();
        });
        return session;
    }

    private void persist(MapSession session, String previousId) {
        Duration interval = session.getMaxInactiveInterval();
        long expires = interval.isNegative() || interval.isZero() ? Long.MAX_VALUE
            : session.getLastAccessedTime().plus(interval).toEpochMilli();
        if (!store(previousId, session.getId(), SessionJson.serialize(session), expires)) {
            throw new IllegalStateException("Session was invalidated or expired");
        }
    }

    protected abstract byte[] load(String id);
    protected abstract boolean store(String previousId, String id, byte[] json, long expires);
}
