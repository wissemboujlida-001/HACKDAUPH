package tn.nutq.web.securite;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Compte.Role;
import tn.nutq.web.model.Patient;

import java.io.IOException;
import java.util.Collections;
import java.util.Optional;

/**
 * Réserve chaque espace adulte au bon rôle, et l'espace enfant à un enfant identifié.
 * Le lien entre un compte et ses patients est vérifié dans les contrôleurs.
 */
@Configuration
public class AccesEspaces implements WebMvcConfigurer {

    /** Nom de l'attribut de session qui contient le compte connecté. */
    public static final String COMPTE = "compte";

    /** Nom de l'attribut de session qui contient la page demandée avant la connexion. */
    public static final String DESTINATION = "destination";

    /** Nom de l'attribut de session qui contient l'enfant que le parent est en train d'inscrire. */
    public static final String INSCRIPTION = "inscription";

    /** Nom de l'attribut de session qui contient le patient en train de jouer. */
    public static final String JOUEUR = "joueur";

    private static final String PARTIE = "nutq.jeu:";

    /** Chaque partie est accessible après identification du joueur. L'enfant est fourni par le serveur. */
    public static String cleDuJeu(Patient joueur, String rubrique) {
        return PARTIE + joueur.id() + ":" + rubrique;
    }

    public static void effacerIdentite(HttpSession session) {
        Collections.list(session.getAttributeNames()).stream().filter(nom -> !nom.startsWith(PARTIE))
            .forEach(session::removeAttribute);
    }

    private final AppareilEnfant appareil;

    public AccesEspaces(AppareilEnfant appareil) {
        this.appareil = appareil;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registre) {
        for (Role role : Role.values()) {
            registre.addInterceptor(new Controle(role)).addPathPatterns(role.espace(), role.espace() + "/**");
        }
        registre.addInterceptor(new ControleJoueur(appareil))
            .addPathPatterns("/enfant", "/enfant/**", "/exercice", "/exercice/**", "/bilan", "/api/analyser-audio")
            .excludePathPatterns("/enfant/entree");
    }

    /**
     * Il faut savoir quel enfant joue pour lui donner ses mots et envoyer ses résultats à la bonne personne.
     * Dès qu'il joue, l'adulte connecté sur le même navigateur est déconnecté : l'enfant ne peut pas ouvrir son espace.
     */
    private record ControleJoueur(AppareilEnfant appareil) implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) throws IOException {
            Optional<Patient> joueur = appareil.joueur(requete);
            if (joueur.isPresent()) {
                appareil.restaurer(requete, joueur.get());
                return true;
            }
            if (requete.getRequestURI().contains("/api/")) {
                reponse.sendError(HttpServletResponse.SC_FORBIDDEN); // appel JavaScript : pas de redirection
            } else {
                reponse.sendRedirect(requete.getContextPath() + "/enfant/entree");
            }
            return false;
        }
    }

    private record Controle(Role role) implements HandlerInterceptor {

        @Override
        public boolean preHandle(HttpServletRequest requete, HttpServletResponse reponse, Object handler) throws IOException {
            // Après déconnexion, le bouton « retour » ne doit pas réafficher la page
            reponse.setHeader("Cache-Control", "no-store");

            HttpSession session = requete.getSession(false);
            if (session != null && session.getAttribute(COMPTE) instanceof Compte compte && compte.role() == role) {
                return true;
            }
            if (requete.getRequestURI().endsWith("/propositions")) {
                reponse.sendError(HttpServletResponse.SC_FORBIDDEN); // appel JavaScript : pas de redirection
            } else {
                if ("GET".equals(requete.getMethod())) {
                    requete.getSession().setAttribute(DESTINATION,
                        requete.getRequestURI().substring(requete.getContextPath().length()));
                }
                reponse.sendRedirect(requete.getContextPath() + "/connexion?espace=" + role.name().toLowerCase());
            }
            return false;
        }
    }
}
