package at.gv.egiz.pdfas.web.test;

import lombok.Getter;
import lombok.SneakyThrows;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;

import at.gv.egiz.pdfas.web.store.RequestStore;

@SpringBootTest
public class SpringIntegrationTests {
  @Autowired SessionRepository<MapSession> sessionRepository;

  @Test
  @SneakyThrows
  public void sessionRepositoryIsTheRequestStore() {
    Assertions.assertSame(RequestStore.getInstance(), sessionRepository);
  }

  @BeforeAll
  @SneakyThrows
  public static void classInitializer() {
    final String current = new java.io.File(".").getCanonicalPath();
    System.setProperty("pdf-as-web.conf",
        current + "/src/test/resources/config/pdfas/pdf-as-web.properties");
  }

  @Value("${dummy.springtest.parameter:#{null}}")
  @Getter
  String dummy;

  @Test
  @SneakyThrows
  public void springPropertySourceTest() {
    // this is set in pdf-as-web.properties in the test resources, as loaded by the class initializer
    Assertions.assertEquals("42", dummy);
  }

}
