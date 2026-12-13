package tn.nutq.web.securite;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.WebUtils;
import tn.nutq.web.model.Patient;
import tn.nutq.web.service.PatientService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/** L'appareil se souvient du joueur grâce à un secret aléatoire révocable, indépendant du code enfant. */
@Component
public class AppareilEnfant {
    private static final String COOKIE = "nutq-joueur";
    private static final String EMPREINTE = "empreinteAppareilEnfant";
    private static final Duration DUREE = Duration.ofDays(30);
    private static final Pattern FORMAT = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final SecureRandom hasard = new SecureRandom();
    private final PatientService patients;
    private final JdbcClient base;

    public AppareilEnfant(PatientService patients, JdbcClient base) {
        this.patients = patients;
        this.base = base;
        base.sql("""
            CREATE TABLE IF NOT EXISTS appareil_enfant (
                empreinte VARCHAR(64) PRIMARY KEY,
                identifiant VARCHAR(80) NOT NULL,
                fin BIGINT NOT NULL
            )""").update();
    }

    public Optional<Patient> joueur(HttpServletRequest requete) {
        return cle(requete).flatMap(empreinte -> base.sql("""
            SELECT identifiant FROM appareil_enfant WHERE empreinte = :empreinte AND fin > :maintenant
            """).param("empreinte", empreinte).param("maintenant", Instant.now().getEpochSecond())
            .query(String.class).optional()).flatMap(patients::parIdentifiant);
    }

    @Transactional
    public void commencer(Patient patient, HttpServletRequest requete, HttpServletResponse reponse) {
        revoquer(requete);
        byte[] alea = new byte[32];
        hasard.nextBytes(alea);
        String jeton = Base64.getUrlEncoder().withoutPadding().encodeToString(alea);
        String empreinte = empreinte(jeton);
        Instant maintenant = Instant.now();
        base.sql("DELETE FROM appareil_enfant WHERE fin <= :maintenant").param("maintenant", maintenant.getEpochSecond()).update();
        base.sql("INSERT INTO appareil_enfant (empreinte, identifiant, fin) VALUES (:empreinte, :enfant, :fin)")
            .param("empreinte", empreinte).param("enfant", patient.identifiant())
            .param("fin", maintenant.plus(DUREE).getEpochSecond()).update();
        ouvrirSession(requete, patient, empreinte);
        ecrire(jeton, DUREE, requete, reponse);
    }

    public void restaurer(HttpServletRequest requete, Patient patient) {
        HttpSession session = requete.getSession();
        if (!(session.getAttribute(AccesEspaces.JOUEUR) instanceof Patient precedent)
                || !precedent.id().equals(patient.id()) || session.getAttribute(AccesEspaces.COMPTE) != null) {
            ouvrirSession(requete, patient, cle(requete).orElseThrow());
        } else {
            session.setAttribute(AccesEspaces.JOUEUR, patient);
        }
    }

    private static void ouvrirSession(HttpServletRequest requete, Patient patient, String empreinte) {
        HttpSession session = requete.getSession();
        requete.changeSessionId();
        // Une invitation, une connexion adulte en cours ou les données d'un autre joueur restent privées.
        AccesEspaces.effacerIdentite(session);
        session.setAttribute(AccesEspaces.JOUEUR, patient);
        session.setAttribute(EMPREINTE, empreinte);
    }

    public void oublier(HttpServletRequest requete, HttpServletResponse reponse) {
        revoquer(requete);
        HttpSession session = requete.getSession();
        session.removeAttribute(EMPREINTE);
        session.removeAttribute(AccesEspaces.JOUEUR);
        requete.changeSessionId();
        ecrire("", Duration.ZERO, requete, reponse);
    }

    private void revoquer(HttpServletRequest requete) {
        cle(requete).ifPresent(empreinte -> base.sql("DELETE FROM appareil_enfant WHERE empreinte = :empreinte")
            .param("empreinte", empreinte).update());
    }

    private static Optional<String> cle(HttpServletRequest requete) {
        if (WebUtils.getSessionAttribute(requete, EMPREINTE) instanceof String empreinte) {
            return Optional.of(empreinte);
        }
        Cookie cookie = WebUtils.getCookie(requete, COOKIE);
        return cookie != null && FORMAT.matcher(cookie.getValue()).matches()
            ? Optional.of(empreinte(cookie.getValue())) : Optional.empty();
    }

    private static String empreinte(String jeton) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jeton.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void ecrire(String valeur, Duration duree, HttpServletRequest requete, HttpServletResponse reponse) {
        reponse.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, valeur)
            .path("/").maxAge(duree).httpOnly(true).secure(requete.isSecure()).sameSite("Lax").build().toString());
    }
}
