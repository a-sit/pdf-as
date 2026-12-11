package at.gv.egiz.pdfas.web.store;

import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.hibernate.exception.ConstraintViolationException;
import org.hibernate.service.ServiceRegistry;
import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.store.db.Request;
import at.gv.egiz.pdfas.web.store.db.Response;
import at.gv.egiz.pdfas.web.store.db.HttpSessionEntry;

@Slf4j
public class DBRequestStore extends IRequestStore {

  private final @NonNull SessionFactory sessions;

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

  public void checkHealth() {
    try (Session session = sessions.openSession()) {
      session.createSelectionQuery("select id from Request", String.class).setMaxResults(1).getResultList();
      session.createSelectionQuery("select id from Response", String.class).setMaxResults(1).getResultList();
      session.createSelectionQuery("select id from HttpSessionEntry", String.class).setMaxResults(1).getResultList();
    }
  }

  @Override
  protected void doExpiredCleanup() {
    long now = System.currentTimeMillis();
    log.info("Clearing expired entries");
    sessions.inTransaction(session -> {
      session.createMutationQuery("delete from HttpSessionEntry where expires <= :now")
          .setParameter("now", now).executeUpdate();
      session.createMutationQuery("delete from Request where expires <= :now")
          .setParameter("now", now).executeUpdate();
      session.createMutationQuery("delete from Response where expires <= :now")
          .setParameter("now", now).executeUpdate();
    });
  }

  @Override
  protected void doDeleteSession(@NonNull String id) {
    sessions.inTransaction(session -> session.createMutationQuery("delete from HttpSessionEntry where id = :id")
        .setParameter("id", id).executeUpdate());
  }

  @Override
  protected String doCreateRequest(byte @NonNull[] json) {
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Request dbRequest = new Request();
          dbRequest.setJson(json);
          dbRequest.setExpires(System.currentTimeMillis() + WebConfiguration.getDBTimeout() * 1000L);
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
  protected byte[] doFetchRequest(@NonNull String id) {
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Request dbRequest = session.find(Request.class, id);
          if (dbRequest == null || dbRequest.getExpires() <= System.currentTimeMillis()) {
              tx.commit();
              return null;
          }

          final byte[] request = dbRequest.getJson();
          session.remove(dbRequest);

          tx.commit();
          return request;
      } catch (final Throwable e) {
          log.error("Failed to fetch Request", e);
          if (tx != null) tx.rollback();
          return null;
      }

  }

  @Override
  protected String doCreateResponse(byte @NonNull[] response) {
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Response dbRequest = new Response();
          dbRequest.setSignedResponse(response);
          dbRequest.setExpires(System.currentTimeMillis() + WebConfiguration.getDBTimeout() * 1000L);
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
  protected byte[] doFetchResponse(@NonNull String id) {
      Transaction tx = null;
      try (Session session = sessions.openSession()) {
          tx = session.beginTransaction();
          final Response dbResponse = session.find(Response.class, id);
          if (dbResponse == null || dbResponse.getExpires() <= System.currentTimeMillis()) {
              tx.commit();
              return null;
          }

          final byte[] response = dbResponse.getSignedResponse();

          session.remove(dbResponse);

          tx.commit();
          return response;
      } catch (final Throwable e) {
          log.error("Failed to fetch Response", e);
          if (tx != null) tx.rollback();
          return null;
      }
  }
}
