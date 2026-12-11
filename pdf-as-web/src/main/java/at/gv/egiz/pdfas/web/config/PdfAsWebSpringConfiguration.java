package at.gv.egiz.pdfas.web.config;

import lombok.Getter;
import lombok.NonNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class PdfAsWebSpringConfiguration {
  @jakarta.annotation.PostConstruct
  void configure() {
    WebConfiguration.configure(pdfAsWebConfPath);
  }

  /** path to pdf-as-web.properties as loaded from spring sources */
  @Value("${pdf-as-web.conf}")
  @Getter
  @NonNull String pdfAsWebConfPath;
}
