package tn.nutq.web.compte;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.nutq.web.model.Compte;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Vérification de l'e-mail ou du téléphone d'un nouveau compte, par un code à 6 chiffres.
 * Le code est valable 15 minutes, 5 essais au plus ; un nouveau code peut être demandé après 30 secondes.
 */
@Service
public class VerificationContact {

    public static final Duration VALIDITE = Duration.ofMinutes(15);
    public static final int ESSAIS = 5;
    public static final Duration ATTENTE_RENVOI = Duration.ofSeconds(30);
    private static final int ENVOIS_PAR_HEURE = 5;

    /** Issue d'une saisie de code. compte : le compte ouvert si le code est bon. */
    public record Resultat(Compte compte, String erreur) {
        public boolean isReussi() {
            return compte != null;
        }
    }

    private final ComptesEnBase base;
    private final EnvoiCode envoi;

    public VerificationContact(ComptesEnBase base, EnvoiCode envoi) {
        this.base = base;
        this.envoi = envoi;
    }

    /**
     * Crée un nouveau code et l'envoie. Refuse si le précédent a été envoyé il y a moins de 30 secondes.
     * @throws IllegalStateException avec un message affichable
     */
    @Transactional
    public EnvoiCode.Envoi envoyer(String identifiant) {
        ComptesEnBase.Ligne l = base.parIdentifiant(identifiant)
            .map(compte -> base.verrouillerContact(compte.id()))
            .filter(x -> !x.verifie() && x.contact() != null)
            .orElseThrow(() -> new IllegalStateException("Ce compte n'attend pas de vérification."));
        LocalDateTime maintenant = LocalDateTime.now();
        if (l.codeEnvoye() != null && l.codeEnvoye().plus(ATTENTE_RENVOI).isAfter(maintenant)) {
            throw new IllegalStateException("Un code vient d'être envoyé. Attendez quelques secondes avant d'en demander un autre.");
        }
        boolean nouvelleHeure = l.debutEnvois() == null || !l.debutEnvois().plusHours(1).isAfter(maintenant);
        int nombre = nouvelleHeure ? 1 : l.nombreEnvois() + 1;
        if (nombre > ENVOIS_PAR_HEURE) {
            throw new IllegalStateException("Vous avez déjà demandé cinq codes en une heure. Réessayez plus tard.");
        }
        String code = MotsDePasse.nouveauCode();
        base.nouveauCode(l.id(), MotsDePasse.empreinteCode(l.id(), code), maintenant.plus(VALIDITE), maintenant,
            envoi.enDemonstration(l.typeContact()), nouvelleHeure ? maintenant : l.debutEnvois(), nombre);
        // Si le transport échoue, la transaction restitue le précédent code et son nombre d'essais.
        return envoi.envoyer(l.contact(), l.typeContact(), code);
    }

    public boolean codeEnCours(ComptesEnBase.Ligne compte) {
        return !compte.verifie() && compte.code() != null && compte.codeExpire() != null
            && compte.codeExpire().isAfter(LocalDateTime.now()) && compte.codeEssais() < ESSAIS
            && (!compte.codeDemo() || envoi.enDemonstration(compte.typeContact()));
    }

    @Transactional
    public Resultat verifier(String identifiant, String saisie) {
        ComptesEnBase.Ligne l = base.parIdentifiant(identifiant).map(c -> base.verrouillerContact(c.id())).orElse(null);
        if (l == null || l.verifie()) {
            return new Resultat(null, "Ce compte n'attend pas de vérification.");
        }
        if (l.code() == null || l.codeExpire() == null || !l.codeExpire().isAfter(LocalDateTime.now())
                || (l.codeDemo() && !envoi.enDemonstration(l.typeContact()))) {
            return new Resultat(null, "Ce code a expiré. Demandez un nouveau code.");
        }
        if (l.codeEssais() >= ESSAIS) {
            return new Resultat(null, "Trop d'essais. Demandez un nouveau code.");
        }
        String code = saisie == null ? "" : saisie.replaceAll("\\s", "");
        if (!code.matches("\\d{6}") || !MotsDePasse.verifierCode(l.id(), code, l.code())) {
            base.essaiRate(l.id());
            int restants = ESSAIS - l.codeEssais() - 1;
            return new Resultat(null, restants > 0
                ? "Ce code n'est pas le bon. Encore " + restants + (restants > 1 ? " essais." : " essai.")
                : "Trop d'essais. Demandez un nouveau code.");
        }
        base.verifie(l.id());
        return new Resultat(l.compte(), null);
    }
}
