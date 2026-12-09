package at.gv.egiz.pdfas.web.config;

import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.catalina.session.StandardManager;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.convert.DurationStyle;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.tomcat.TomcatContextCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.MapSession;
import org.springframework.session.SessionRepository;
import org.springframework.session.web.http.CookieHttpSessionIdResolver;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.session.web.http.HttpSessionIdResolver;
import org.springframework.session.web.http.SessionRepositoryFilter;

import at.gv.egiz.pdfas.web.exception.PdfAsStoreException;
import at.gv.egiz.pdfas.web.store.IRequestStore;
import at.gv.egiz.pdfas.web.store.RequestStore;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
public class HttpSessionConfiguration {
    private static final Set<String> URL_SESSION_ENDPOINTS = Set.of(
        "/DataURL", "/DataURLSL20", "/PDFURLData", "/ProvidePDF", "/PDFData", "/ErrorPage", "/signCert", "/signData");
    private static final Pattern URL_SESSION_ID = Pattern.compile(";jsessionid=([^;/]*)");

    @Bean
    public TomcatContextCustomizer disableNativeSessions() {
        return context -> {
            var manager = new StandardManager();
            manager.setMaxActiveSessions(0);
            manager.setPathname("");
            context.setManager(manager);
        };
    }

    /** A rejected URL ID is empty, rather than null, so it still suppresses cookie writes. */
    private static String urlSessionId(HttpServletRequest request) {
        // Tomcat hides URL IDs behind cookies, and forwards hide them behind a rewritten URI.
        while (request instanceof HttpServletRequestWrapper wrapper) {
            request = (HttpServletRequest) wrapper.getRequest();
        }
        var matcher = URL_SESSION_ID.matcher(request.getRequestURI());
        if (!matcher.find()) return null;
        String id = matcher.group(1);
        return matcher.find() || !URL_SESSION_ENDPOINTS.contains(request.getServletPath()) ? "" : id;
    }

    @Bean
    public IRequestStore sessionRepository(PdfAsWebSpringConfiguration configuration,
            @Value("${server.servlet.session.timeout:30m}") String timeout)
            throws PdfAsStoreException {
        var repository = RequestStore.getInstance();
        repository.setDefaultMaxInactiveInterval(DurationStyle.detectAndParse(timeout, ChronoUnit.SECONDS));
        return repository;
    }

    @Bean
    public FilterRegistrationBean<SessionRepositoryFilter<MapSession>> sessionRepositoryFilter(
            SessionRepository<MapSession> repository) {
        var cookies = new DefaultCookieSerializer();
        cookies.setCookieName("JSESSIONID");
        cookies.setUseBase64Encoding(false);
        cookies.setSameSite("None");
        var resolver = new CookieHttpSessionIdResolver();
        resolver.setCookieSerializer(cookies);
        var filter = new SessionRepositoryFilter<>(repository);
        filter.setHttpSessionIdResolver(new HttpSessionIdResolver() {
            @Override
            public List<String> resolveSessionIds(HttpServletRequest request) {
                String id = urlSessionId(request);
                if (id != null && !id.isEmpty()) {
                    return List.of(id);
                }
                return resolver.resolveSessionIds(request);
            }

            @Override
            public void setSessionId(HttpServletRequest request, HttpServletResponse response, String id) {
                if (urlSessionId(request) == null) {
                    resolver.setSessionId(request, response, id);
                }
            }

            @Override
            public void expireSession(HttpServletRequest request, HttpServletResponse response) {
                if (urlSessionId(request) == null) {
                    resolver.expireSession(request, response);
                }
            }
        });
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(SessionRepositoryFilter.DEFAULT_ORDER);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        registration.addUrlPatterns("/*");
        return registration;
    }
}
