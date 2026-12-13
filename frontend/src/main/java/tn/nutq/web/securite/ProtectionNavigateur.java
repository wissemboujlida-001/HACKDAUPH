package tn.nutq.web.securite;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tn.nutq.web.compte.DemonstrationLocale;

import java.io.IOException;
import java.net.URI;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Set;

@Component
@Order(1)
public class ProtectionNavigateur extends OncePerRequestFilter {
    private static final Set<String> LECTURE = Set.of("GET", "HEAD", "OPTIONS");
    private static final SecureRandom ALEA = new SecureRandom();
    private static final Set<String> HOTES_LOCAUX = Set.of("localhost", "127.0.0.1", "[::1]", "::1", "[0:0:0:0:0:0:0:1]");
    private final boolean demonstrationLocale;

    public ProtectionNavigateur(Environment environnement) {
        demonstrationLocale = DemonstrationLocale.liaisonLocale(environnement)
            && (DemonstrationLocale.comptesActifs(environnement)
                || environnement.getProperty("nutq.verification.demo", Boolean.class, false));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse rep, FilterChain suite)
            throws IOException, ServletException {
        byte[] octets = new byte[18];
        ALEA.nextBytes(octets);
        String nonce = Base64.getEncoder().encodeToString(octets);
        req.setAttribute("nonceCsp", nonce);
        rep.setHeader("X-Content-Type-Options", "nosniff");
        rep.setHeader("X-Frame-Options", "DENY");
        rep.setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        rep.setHeader("Permissions-Policy", "camera=(self), microphone=(self), geolocation=()");
        rep.setHeader("Content-Security-Policy",
            "default-src 'self'; base-uri 'none'; object-src 'none'; frame-ancestors 'none'; form-action 'self'; "
            + "script-src 'self' 'nonce-" + nonce + "' 'wasm-unsafe-eval'; script-src-attr 'none'; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; "
            + "img-src 'self' data: blob:; media-src 'self' blob:; connect-src 'self'; "
            + "worker-src 'self' blob:; frame-src https://www.youtube-nocookie.com");
        if (req.isSecure()) rep.setHeader("Strict-Transport-Security", "max-age=31536000");
        if (!req.getServletPath().matches("/(css|img|js|nutq)/.*")) rep.setHeader("Cache-Control", "no-store");
        if (demonstrationLocale && !HOTES_LOCAUX.contains(req.getServerName().toLowerCase(java.util.Locale.ROOT))) {
            rep.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (!LECTURE.contains(req.getMethod()) && !origineAutorisee(req)) {
            rep.sendError(HttpServletResponse.SC_FORBIDDEN, "Rechargez la page Nutq avant de réessayer.");
            return;
        }
        suite.doFilter(req, rep);
    }

    static boolean origineAutorisee(HttpServletRequest req) {
        if ("cross-site".equals(req.getHeader("Sec-Fetch-Site"))) return false;
        String origine = req.getHeader("Origin");
        String source = origine != null ? origine : req.getHeader("Referer");
        if (source == null || source.length() > 8192) return false;
        try {
            URI uri = URI.create(source);
            if (uri.getHost() == null || uri.getUserInfo() != null || !req.getScheme().equalsIgnoreCase(uri.getScheme())) return false;
            if (origine != null && (!uri.getRawPath().isEmpty() || uri.getQuery() != null || uri.getFragment() != null)) return false;
            int port = uri.getPort() < 0 ? (req.isSecure() ? 443 : 80) : uri.getPort();
            return req.getServerName().equalsIgnoreCase(uri.getHost()) && req.getServerPort() == port;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
