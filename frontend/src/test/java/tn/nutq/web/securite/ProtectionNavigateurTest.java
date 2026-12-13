package tn.nutq.web.securite;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import static org.junit.jupiter.api.Assertions.*;

class ProtectionNavigateurTest {
    @Test
    void lesEcrituresExigentLaMemeOrigineYComprisLePort() {
        var req = new MockHttpServletRequest("POST", "/connexion");
        assertFalse(ProtectionNavigateur.origineAutorisee(req));
        req.addHeader("Referer", "http://localhost/connexion");
        assertTrue(ProtectionNavigateur.origineAutorisee(req));
        req.addHeader("Origin", "http://localhost:8081");
        assertFalse(ProtectionNavigateur.origineAutorisee(req));
        req.removeHeader("Origin");
        req.addHeader("Origin", "null");
        assertFalse(ProtectionNavigateur.origineAutorisee(req));
        req.removeHeader("Origin");
        req.addHeader("Origin", "http://localhost");
        assertTrue(ProtectionNavigateur.origineAutorisee(req));
        req.addHeader("Sec-Fetch-Site", "cross-site");
        assertFalse(ProtectionNavigateur.origineAutorisee(req));
    }

    @Test
    void laDemoLocaleEtLesPagesSensiblesSontProtegees() throws Exception {
        var protection = new ProtectionNavigateur(new MockEnvironment().withProperty("server.address", "127.0.0.1")
            .withProperty("nutq.demo.comptes-actifs", "true"));
        var req = new MockHttpServletRequest("GET", "/connexion/verification");
        var rep = new MockHttpServletResponse();
        protection.doFilter(req, rep, new MockFilterChain());
        assertEquals("no-store", rep.getHeader("Cache-Control"));
        assertTrue(rep.getHeader("Content-Security-Policy").contains("'nonce-" + req.getAttribute("nonceCsp") + "'"));
        req.setServerName("autre.example");
        rep = new MockHttpServletResponse();
        protection.doFilter(req, rep, new MockFilterChain());
        assertEquals(403, rep.getStatus());
    }

    @Test
    void laLimiteDuCompteEstPartageeEntreLesSessions() throws Exception {
        var limite = new LimiteTentatives();
        for (int i = 0; i <= 12; i++) {
            var req = new MockHttpServletRequest("POST", "/connexion");
            req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, "/connexion");
            req.setParameter("identifiant", i % 2 == 0 ? "Compte-exemple" : "compte-exemple");
            req.setRemoteAddr("192.0.2." + i);
            var rep = new MockHttpServletResponse();
            assertEquals(i < 12, limite.preHandle(req, rep, this));
            if (i == 12) assertEquals(429, rep.getStatus());
        }
    }
}
