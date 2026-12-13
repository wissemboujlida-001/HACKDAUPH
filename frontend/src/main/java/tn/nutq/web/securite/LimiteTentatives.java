package tn.nutq.web.securite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.nutq.web.compte.ContactTelephone;

import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Limites communes aux sessions de cette instance, avant toute vérification coûteuse d'identifiants. */
@Configuration
public class LimiteTentatives implements HandlerInterceptor, WebMvcConfigurer {
    private static final long FENETRE = Duration.ofMinutes(5).toMillis();
    private static final int CAPACITE = 20000;
    private record Compteur(long fin, int nombre) {}
    private final Map<String, Compteur> compteurs = new HashMap<>();
    private long prochainNettoyage;

    @Override
    public void addInterceptors(InterceptorRegistry registre) {
        registre.addInterceptor(this).addPathPatterns("/connexion", "/inscription", "/inscription/verification",
            "/inscription/verification/renvoi", "/enfant/entree", "/parents/code");
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse rep, Object handler) throws IOException {
        if (!"POST".equals(req.getMethod())) return true;
        String route = (String) req.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        boolean autorise = compter(route + ":ip:" + req.getRemoteAddr(), 40);
        if (autorise && "/connexion".equals(route)) {
            String identifiant = req.getParameter("identifiant");
            autorise = identifiant != null && identifiant.length() <= 100
                && compter("compte:" + ContactTelephone.international(identifiant).orElseGet(
                    () -> identifiant.strip().toLowerCase(Locale.ROOT)), 12);
        }
        if (!autorise) {
            rep.setHeader("Retry-After", Long.toString(FENETRE / 1000));
            rep.sendError(429, "Trop de tentatives. Réessayez dans cinq minutes.");
        }
        return autorise;
    }

    private synchronized boolean compter(String cle, int maximum) {
        long maintenant = System.currentTimeMillis();
        if (maintenant >= prochainNettoyage) {
            compteurs.values().removeIf(c -> c.fin() <= maintenant);
            prochainNettoyage = maintenant + 30000;
        }
        Compteur actuel = compteurs.get(cle);
        if (actuel == null || actuel.fin() <= maintenant) {
            if (actuel == null && compteurs.size() >= CAPACITE) return false;
            compteurs.put(cle, new Compteur(maintenant + FENETRE, 1));
            return true;
        }
        if (actuel.nombre() >= maximum) return false;
        compteurs.put(cle, new Compteur(actuel.fin(), actuel.nombre() + 1));
        return true;
    }
}
