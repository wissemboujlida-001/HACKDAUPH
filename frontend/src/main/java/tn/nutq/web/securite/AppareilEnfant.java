package tn.nutq.web.securite;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.util.WebUtils;
import tn.nutq.web.model.Patient;
import tn.nutq.web.service.PatientService;

import java.time.Duration;
import java.util.Optional;

/** Se souvient, par un cookie, de l'enfant qui joue sur cet appareil : il n'a pas à réécrire son identifiant. */
@Component
public class AppareilEnfant {

    private static final String COOKIE = "nutq-joueur";
    private static final Duration DUREE = Duration.ofDays(180);

    private final PatientService patients;

    public AppareilEnfant(PatientService patients) {
        this.patients = patients;
    }

    /** L'enfant en train de jouer, sinon celui dont l'appareil se souvient. */
    public Optional<Patient> joueur(HttpServletRequest requete) {
        if (WebUtils.getSessionAttribute(requete, AccesEspaces.JOUEUR) instanceof Patient patient) {
            return Optional.of(patient);
        }
        Cookie cookie = WebUtils.getCookie(requete, COOKIE);
        return cookie == null ? Optional.empty() : patients.parIdentifiant(cookie.getValue());
    }

    public void commencer(Patient patient, HttpServletRequest requete, HttpServletResponse reponse) {
        requete.getSession().setAttribute(AccesEspaces.JOUEUR, patient);
        ecrire(patient.identifiant(), DUREE, requete, reponse);
    }

    public void oublier(HttpServletRequest requete, HttpServletResponse reponse) {
        requete.getSession().removeAttribute(AccesEspaces.JOUEUR);
        ecrire("", Duration.ZERO, requete, reponse);
    }

    private static void ecrire(String valeur, Duration duree, HttpServletRequest requete, HttpServletResponse reponse) {
        reponse.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, valeur)
            .path("/").maxAge(duree).httpOnly(true).secure(requete.isSecure()).sameSite("Lax").build().toString());
    }
}
