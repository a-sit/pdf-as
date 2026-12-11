package at.gv.egiz.pdfas.web.store;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;

import kotlin.Pair;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.query.MutationQuery;
import org.hibernate.service.ServiceRegistry;
import at.gv.egiz.pdfas.api.processing.PdfasSignRequest;
import at.gv.egiz.pdfas.api.processing.PdfasSignResponse;
import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.stats.StatisticEvent;
import at.gv.egiz.pdfas.web.store.db.Request;
import at.gv.egiz.pdfas.web.store.db.Response;
import at.gv.egiz.pdfas.web.store.db.HttpSessionEntry;
import at.gv.egiz.pdfas.web.session.JsonSessionRepository;

@Slf4j
public class DBRequestStore extends JsonSessionRepository implements IRequestStore {

  private final SessionFactory sessions;

  public DBRequestStore() {
    final Configuration cfg = new Configuration();
    cfg.addAnnotatedClass(Request.class);
    cfg.addAnnotatedClass(Response.class);
    cfg.addAnnotatedClass(HttpSessionEntry.class);
    cfg.setProperties(WebConfiguration.getHibernateProps());
    cfg.getProperties().putIfAbsent("hibernate.hbm2ddl.auto", "update");

    ServiceRegistry serviceRegistry = new StandardServiceRegistryBuilder().applySettings(
                cfg.getProperties()).build();

    sessions = cfg.buildSessionFactory(serviceRegistry);
  }

  @Override
  protected byte[] doLoadSession(@NonNull String id) {
    return sessions.fromTransaction(session -> {
      HttpSessionEntry entry = session.find(HttpSessionEntry.class, id);
      return entry == null ? null : entry.getJson();
    });
  }

  @Override
  protected boolean doCreateSession(@NonNull String id, byte @NonNull[] json, long expires) {
    try {
      sessions.inTransaction(session -> session.persist(new HttpSessionEntry(id, expires, json)));
      return true;
    } catch (ConstraintViolationException exception) {
      // Only ID collisions are retryable.
      if (exception.getKind() == ConstraintViolationException.ConstraintKind.UNIQUE)
        return false;
      throw exception;
    }
  }

  @Override
  protected void doUpdateSession(@NonNull String id, @NonNull String existingId, byte @NonNull[] json, long expires) {
    sessions.inTransaction(session -> {
      int updated = session.createMutationQuery("update HttpSessionEntry set id = :id, json = :json, expires = :expires"
              + " where id = :previousId and expires > :now")
          .setParameter("id", id).setParameter("json", json).setParameter("expires", expires)
          .setParameter("previousId", existingId).setParameter("now", System.currentTimeMillis()).executeUpdate();
      if (updated == 0) throw new IllegalStateException("Unknown HTTP Session");
    });
  }

  @Override
  protected void doCleanupSessions() {
    sessions.inTransaction(session ->
        session.createMutationQuery("delete from HttpSessionEntry where expires <= :now")
          .setParameter("now", System.currentTimeMillis()).executeUpdate());
  }

  @Override
  protected void doDeleteSession(@NonNull String id) {
    sessions.inTransaction(session -> session.createMutationQuery("delete from HttpSessionEntry where id = :id")
        .setParameter("id", id).executeUpdate());
  }

  private void cleanOldRequests() {
    final int seconds = WebConfiguration.getDBTimeout();
    final Calendar calendar = Calendar.getInstance();
    calendar.add(Calendar.SECOND, -1 * seconds);
    final Date date = calendar.getTime();
    final SimpleDateFormat dt = new SimpleDateFormat("yyyy-MM-dd hh:mm:ss");
    log.info("Clearing Entries before: " + dt.format(date));
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final MutationQuery query = session.createMutationQuery("delete from Request as req"
                  + " where req.created < :date");
          query.setParameter("date", calendar.getTime());
          query.executeUpdate();
          tx.commit();
      } catch (final Throwable e) {
          log.error("Failed to save Request", e);
          if (tx != null) tx.rollback();
      }
  }

  public void cleanOldRequestException() {
    final int seconds = WebConfiguration.getDBTimeout();
    final Calendar calendar = Calendar.getInstance();
    calendar.add(Calendar.SECOND, -1 * seconds);
    final Date date = calendar.getTime();
    final SimpleDateFormat dt = new SimpleDateFormat("yyyy-MM-dd hh:mm:ss");
    log.info("Clearing Entries before: " + dt.format(date));
      try (Session session = sessions.openSession()) {
          final MutationQuery query = session.createMutationQuery("delete from Request as req"
                  + " where req.created < :date");
          query.setParameter("date", calendar.getTime());
          query.executeUpdate();

          final MutationQuery queryResponse = session.createMutationQuery("delete from Response as req"
                  + " where req.created < :date");
          queryResponse.setParameter("date", calendar.getTime());
          queryResponse.executeUpdate();

      }
  }

  @Override
  public String createNewStoreEntry(PdfasSignRequest request,
      StatisticEvent event) {
    // Clean Old Requests
    this.cleanOldRequests();
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Request dbRequest = new Request();
          dbRequest.setSignRequest(request);
          dbRequest.setStatisticEvent(event);
          dbRequest.setCreated(Calendar.getInstance().getTime());
          session.persist(dbRequest);

          tx.commit();
          return dbRequest.getId();
      } catch (final Throwable e) {
          log.error("Failed to save Request", e);
          if (tx != null) tx.rollback();
          return null;
      }
  }

  @Override
  public Pair<PdfasSignRequest, StatisticEvent> fetchStoreEntry(String id) {
    // Clean Old Requests
    this.cleanOldRequests();

      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Request dbRequest = session.find(Request.class, id);
          if (dbRequest == null) {
              tx.commit();
              return null;
          }

          final PdfasSignRequest request = dbRequest.getSignRequest();
          final StatisticEvent event = dbRequest.getStatisticEvent();
          session.remove(dbRequest);

          tx.commit();
          return new Pair<>(request, event);
      } catch (final Throwable e) {
          log.error("Failed to fetch Request", e);
          if (tx != null) tx.rollback();
          return null;
      }

  }

  @Override
  public String createNewResponseEntry(PdfasSignResponse response) {
    // Clean Old Requests
    this.cleanOldRequests();
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Response dbRequest = new Response();
          dbRequest.setSignedResponse(response);
          dbRequest.setCreated(Calendar.getInstance().getTime());
          session.persist(dbRequest);

          tx.commit();
          return dbRequest.getId();
      } catch (final Throwable e) {
          log.error("Failed to save Request", e);
          if (tx != null) tx.rollback();
          return null;
      }
  }

  @Override
  public PdfasSignResponse fetchStoreResponse(String id) {
    // Clean Old Requests
    this.cleanOldRequests();

      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Response dbResponse = session.find(Response.class, id);
          if (dbResponse == null) {
              tx.commit();
              return null;
          }

          final PdfasSignResponse request = dbResponse.getSignedResponse();

          session.remove(dbResponse);

          tx.commit();
          return request;
      } catch (final Throwable e) {
          log.error("Failed to fetch Response", e);
          if (tx != null) tx.rollback();
          return null;
      }
  }
}
