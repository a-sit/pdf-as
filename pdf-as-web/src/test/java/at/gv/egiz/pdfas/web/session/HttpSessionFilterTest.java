package at.gv.egiz.pdfas.web.session;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.session.MapSessionRepository;

import at.gv.egiz.pdfas.web.config.HttpSessionConfiguration;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.Cookie;

class HttpSessionFilterTest {
    @Test
    void forwardsCannotHideUrlSessionCookieSuppressionOrBypassItsEndpointScope() throws Exception {
        for (String endpoint : java.util.List.of("/DataURL", "/Sign")) {
            var repository = new MapSessionRepository(new HashMap<>());
            var session = repository.createSession();
            repository.save(session);
            var original = new MockHttpServletRequest("GET", endpoint + ";pdfas_id=" + session.getId());
            original.setServletPath(endpoint);
            original.setDispatcherType(DispatcherType.FORWARD);
            original.setAttribute(RequestDispatcher.FORWARD_REQUEST_URI, original.getRequestURI());
            original.setAttribute(RequestDispatcher.FORWARD_SERVLET_PATH, endpoint);
            var forwarded = new HttpServletRequestWrapper(original) {
                @Override public String getRequestURI() { return "/ErrorPage"; }
                @Override public String getServletPath() { return "/ErrorPage"; }
            };
            var response = new MockHttpServletResponse();
            var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
            filter.doFilter(forwarded, response, (incoming, outgoing) -> {
                var http = (HttpServletRequest) incoming;
                if (endpoint.equals("/DataURL")) {
                    assertEquals(session.getId(), http.getSession(false).getId());
                    http.getSession().invalidate();
                } else {
                    assertNull(http.getSession(false));
                }
                http.getSession();
            });
            assertNull(response.getHeader("Set-Cookie"));
        }
    }

    @Test
    void urlSessionNeverChangesCookiesEvenWhenTomcatPrefersAnExistingCookie() throws Exception {
        var repository = new MapSessionRepository(new HashMap<>());
        var urlSession = repository.createSession();
        var cookieSession = repository.createSession();
        repository.save(urlSession);
        repository.save(cookieSession);
        var request = new MockHttpServletRequest("POST", "/DataURL;pdfas_id=" + urlSession.getId());
        request.setServletPath("/DataURL");
        request.setCookies(new Cookie("PDF_AS_SESSION", cookieSession.getId()));
        request.setRequestedSessionIdFromCookie(true);
        request.setRequestedSessionId(cookieSession.getId());
        var response = new MockHttpServletResponse();
        var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
        filter.doFilter(request, response, (incoming, outgoing) -> {
            var http = (HttpServletRequest) incoming;
            assertEquals(urlSession.getId(), http.getSession(false).getId());
            http.getSession().invalidate();
            http.getSession();
        });
        assertNull(response.getHeader("Set-Cookie"));
        assertNotNull(repository.findById(cookieSession.getId()));
    }

    @Test
    void ambiguousUrlIdsAreNotAccepted() throws Exception {
        var repository = new MapSessionRepository(new HashMap<>());
        var session = repository.createSession();
        repository.save(session);
        var request = new MockHttpServletRequest("POST", "/DataURL;pdfas_id=" + session.getId()
            + ";pdfas_id=" + session.getId());
        request.setServletPath("/DataURL");
        var response = new MockHttpServletResponse();
        var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
        filter.doFilter(request, response, (incoming, outgoing) ->
            assertNull(((HttpServletRequest) incoming).getSession(false)));
        assertNull(response.getHeader("Set-Cookie"));
    }

    @Test
    void redirectRestoresSessionAndInvalidationRejectsOldCookie() throws Exception {
        var repository = new MapSessionRepository(new HashMap<>());
        var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (incoming, outgoing) -> {
            var session = ((HttpServletRequest) incoming).getSession();
            assertTrue(session.isNew());
            session.setAttribute("PDF_FILE_NAME", "document.pdf");
            ((HttpServletResponse) outgoing).sendRedirect("/next");
        });
        assertEquals("/next", response.getRedirectedUrl());
        var cookie = response.getCookie("PDF_AS_SESSION");
        assertNotNull(cookie);
        assertTrue(cookie.isHttpOnly());
        var secondRequest = new MockHttpServletRequest();
        secondRequest.setCookies(cookie);
        var secondResponse = new MockHttpServletResponse();
        filter.doFilter(secondRequest, secondResponse, (incoming, outgoing) -> {
            var restored = ((HttpServletRequest) incoming).getSession(false);
            assertNotNull(restored);
            assertFalse(restored.isNew());
            assertEquals("document.pdf", restored.getAttribute("PDF_FILE_NAME"));
            restored.invalidate();
            assertNull(((HttpServletRequest) incoming).getSession(false));
        });
        var replay = new MockHttpServletRequest();
        replay.setCookies(cookie);
        filter.doFilter(replay, new MockHttpServletResponse(), (incoming, outgoing) ->
            assertNull(((HttpServletRequest) incoming).getSession(false)));
    }

    @Test
    void statelessRequestsDoNotCreateSessions() throws Exception {
        var repository = new MapSessionRepository(new HashMap<>());
        var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
        var response = new MockHttpServletResponse();
        filter.doFilter(new MockHttpServletRequest(), response, (request, outgoing) ->
            assertNull(((HttpServletRequest) request).getSession(false)));
        assertNull(response.getCookie("PDF_AS_SESSION"));
    }

    @Test
    void urlIdsCannotPinCookiesEvenAfterRotationInvalidationOrNewSession() throws Exception {
        for (String endpoint : java.util.List.of("/DataURL", "/DataURLSL20", "/PDFURLData", "/ProvidePDF",
                "/PDFData", "/ErrorPage", "/signCert", "/signData")) {
            var repository = new MapSessionRepository(new HashMap<>());
            var session = repository.createSession();
            session.setAttribute("PDF_STATUS", "signing-state");
            repository.save(session);
            var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
            var request = new MockHttpServletRequest("GET", endpoint + ";pdfas_id=" + session.getId());
            request.setServletPath(endpoint);
            request.setRequestedSessionIdFromURL(true);
            request.setRequestedSessionId(session.getId());
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (incoming, outgoing) -> {
                var http = (HttpServletRequest) incoming;
                assertEquals(session.getId(), http.getSession(false).getId());
                assertEquals("signing-state", http.getSession().getAttribute("PDF_STATUS"));
                http.changeSessionId();
                http.getSession().invalidate();
                http.getSession().setAttribute("PDF_STATUS", "fresh");
            });
            assertNull(response.getHeader("Set-Cookie"), endpoint);
        }
    }

    @Test
    void ignoresUrlIdsOnOtherEndpointsAndNeverPromotesThemToCookies() throws Exception {
        for (String endpoint : java.util.List.of("/Sign", "/Verify", "/userentry", "/DataURL/extra", "/signData/extra")) {
            var repository = new MapSessionRepository(new HashMap<>());
            var session = repository.createSession();
            repository.save(session);
            var filter = new HttpSessionConfiguration().sessionRepositoryFilter(repository).getFilter();
            var request = new MockHttpServletRequest("GET", endpoint + ";pdfas_id=" + session.getId());
            request.setServletPath(endpoint);
            request.setRequestedSessionIdFromURL(true);
            request.setRequestedSessionId(session.getId());
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (incoming, outgoing) -> {
                var http = (HttpServletRequest) incoming;
                assertNull(http.getSession(false), endpoint);
                assertNotEquals(session.getId(), http.getSession().getId(), endpoint);
            });
            assertNull(response.getHeader("Set-Cookie"), endpoint);
        }
    }
}
