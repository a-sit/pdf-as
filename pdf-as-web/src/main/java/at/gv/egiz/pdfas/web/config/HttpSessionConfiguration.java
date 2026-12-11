package at.gv.egiz.pdfas.web.config;

import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import lombok.NonNull;
import org.apache.catalina.session.StandardManager;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.tomcat.TomcatContextCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.SessionRepositoryFilter;

import at.gv.egiz.pdfas.web.exception.PdfAsStoreException;
import at.gv.egiz.pdfas.web.store.IRequestStore;
import at.gv.egiz.pdfas.web.store.RequestStore;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

@Configuration(proxyBeanMethods = false)
public class HttpSessionConfiguration {

    // allows url-specified pdfas_id to take precedence on whitelisted endpoints
    // however, if it is present, there are no writes to the actual session cookie
    // TODO: cleanly separate out pdfas_id (one time?) state tokens vs http sessions
    static class URLSessionAwareSerializer extends DefaultCookieSerializer {
        private static final @NonNull Set<String> URL_SESSION_ENDPOINTS = Set.of(
            "/DataURL", "/DataURLSL20", "/PDFURLData", "/ProvidePDF", "/PDFData", "/ErrorPage", "/signCert", "/signData");
        private static final @NonNull Pattern URL_SESSION_ID = Pattern.compile(";pdfas_id=([^;/]*)");

        /** A rejected URL ID is empty, rather than null, so it still suppresses cookie writes. */
        private static String urlSessionId(@NonNull HttpServletRequest request) {
            // Read the original URI and endpoint, since forwards can rewrite both.
            while (request instanceof HttpServletRequestWrapper wrapper) {
                request = (HttpServletRequest) wrapper.getRequest();
            }
            var matcher = URL_SESSION_ID.matcher(request.getRequestURI());
            if (!matcher.find()) return null;
            String id = matcher.group(1);
            return matcher.find() || !URL_SESSION_ENDPOINTS.contains(request.getServletPath()) ? "" : id;
        }

        public URLSessionAwareSerializer() {
            super();
            setCookieName("PDF_AS_SESSION");
            setUseBase64Encoding(false);
            setSameSite("None");
        }

        @Override
        public @NonNull List<String> readCookieValues(@NonNull HttpServletRequest request) {
            String id = urlSessionId(request);
            return id != null && !id.isEmpty() ? List.of(id) : super.readCookieValues(request);
        }

        @Override
        public void writeCookieValue(@NonNull CookieValue value) {
            if (urlSessionId(value.getRequest()) == null) {
                super.writeCookieValue(value);
            }
        }
    }


    @Bean
    public @NonNull TomcatContextCustomizer disableNativeSessions() {
        return context -> {
            var manager = new StandardManager();
            manager.setMaxActiveSessions(0);
            manager.setPathname("");
            context.setManager(manager);
        };
    }

    @Bean
    public @NonNull IRequestStore sessionRepository(@NonNull PdfAsWebSpringConfiguration configuration,
            @NonNull ServerProperties server)
            throws PdfAsStoreException {
        var repository = RequestStore.getInstance();
        repository.setDefaultMaxInactiveInterval(server.getServlet().getSession().getTimeout());
        return repository;
    }

    @Bean
    public @NonNull FilterRegistrationBean<SessionRepositoryFilter<MapSession>> sessionRepositoryFilter(
            @NonNull SessionRepository<MapSession> repository) {

        var resolver = new CookieHttpSessionIdResolver();
        resolver.setCookieSerializer(new URLSessionAwareSerializer());
        var filter = new SessionRepositoryFilter<>(repository);
        filter.setHttpSessionIdResolver(resolver);
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(SessionRepositoryFilter.DEFAULT_ORDER);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        return registration;
    }
}
