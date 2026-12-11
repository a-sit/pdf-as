package at.gv.egiz.pdfas.web.store;

import at.gv.egiz.pdfas.web.config.WebConfiguration;
import at.gv.egiz.pdfas.web.session.RequestStoreContractTest;
import lombok.SneakyThrows;
import lombok.val;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public class DBRequestStoreTest extends RequestStoreContractTest {
  @Override
  protected DBRequestStore createStore() {
    return database;
  }

  private static DBRequestStore database;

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
    database = new DBRequestStore();
  }

  @Test
  void httpSessionsAreSharedAcrossRepositories() {
    val second = new DBRequestStore();
    val session = database.createSession();
    session.setAttribute("PDF_FILE_NAME", "original.pdf");
    database.save(session);

    val restored = second.findById(session.getId());
    Assertions.assertNotNull(restored);
    Assertions.assertEquals("original.pdf", restored.getAttribute("PDF_FILE_NAME"));
    restored.setAttribute("PDF_FILE_NAME", "updated.pdf");
    restored.changeSessionId();
    second.save(restored);

    Assertions.assertNull(database.findById(session.getId()));
    Assertions.assertEquals("updated.pdf",
        Objects.requireNonNull(database.findById(restored.getId())).getAttribute("PDF_FILE_NAME"));
    database.deleteById(restored.getId());
    Assertions.assertNull(second.findById(restored.getId()));
  }

}
