package tn.nutq.web.compte;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Compte.Role;
import tn.nutq.web.saisie.LecteurCompte;
import tn.nutq.web.service.CompteService;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Comptes des parents et des orthophonistes, enregistrés dans la base de données, mots de passe hachés.
 * Avec nutq.verification.active=true, l'identifiant est un e-mail ou un téléphone, et le compte ne s'ouvre
 * qu'après le code de vérification (VerificationContact). Les comptes de démonstration d'application.properties
 * sont ajoutés à la base au démarrage, déjà vérifiés.
 */
@Service
@Primary
@ConditionalOnProperty(name = "nutq.comptes.base", havingValue = "true", matchIfMissing = true)
public class CompteBase implements CompteService {

    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");

    /** cle du compte, et nom affiché. Les patients de démonstration sont reliés à ces clés. */
    private static final List<String[]> DEMONSTRATION = List.of(
        new String[]{"parent", "Parent de Youssef", "PARENT"},
        new String[]{"parent2", "Parent de Lina et Adam", "PARENT"},
        new String[]{"orthophoniste", "Dr. Amel Ben Ali", "ORTHOPHONISTE"},
        new String[]{"orthophoniste2", "Dr. Karim Trabelsi", "ORTHOPHONISTE"});

    private final ComptesEnBase base;
    private final boolean verification;
    private final boolean comptesExemples;

    public CompteBase(ComptesEnBase base, Environment reglages,
                      @Value("${nutq.verification.active:false}") boolean verification) {
        this.base = base;
        this.verification = verification;
        this.comptesExemples = DemonstrationLocale.comptesActifs(reglages);
        if (!comptesExemples) {
            return;
        }
        for (String[] d : DEMONSTRATION) {
            String identifiant = reglages.getProperty("nutq.demo." + d[0] + ".identifiant");
            String motDePasse = reglages.getProperty("nutq.demo." + d[0] + ".mot-de-passe");
            if (identifiant != null && motDePasse != null) {
                base.comptesDeDemonstration(d[0], identifiant, d[1], Role.valueOf(d[2]), MotsDePasse.hacher(motDePasse));
            }
        }
    }

    /** Seulement un compte vérifié. */
    @Override
    public Optional<Compte> verifier(String identifiant, String motDePasse) {
        return base.parIdentifiant(identifiant)
            .filter(l -> l.verifie() && (comptesExemples || !cleReservee(l.cle())))
            .filter(l -> MotsDePasse.verifier(motDePasse, l.motDePasse()))
            .map(l -> {
                if (MotsDePasse.ancienneEmpreinte(l.motDePasse())) {
                    base.moderniserEmpreinte(l.id(), l.motDePasse(), MotsDePasse.hacher(motDePasse));
                }
                return l.compte();
            });
    }

    /** Le bon mot de passe, mais le compte attend encore son code de vérification. */
    public Optional<ComptesEnBase.Ligne> enAttenteDeVerification(String identifiant, String motDePasse) {
        return base.parIdentifiant(identifiant)
            .filter(l -> !l.verifie() && MotsDePasse.verifier(motDePasse, l.motDePasse()));
    }

    @Override
    public Compte creerParent(String nom, String identifiant, String motDePasse) {
        return creer(nom, identifiant, motDePasse, Role.PARENT);
    }

    @Override
    public Compte creerOrthophoniste(String nom, String identifiant, String motDePasse) {
        return creer(nom, identifiant, motDePasse, Role.ORTHOPHONISTE);
    }

    public boolean isVerificationActive() {
        return verification;
    }

    /** EMAIL, TELEPHONE, ou vide si l'identifiant n'est ni l'un ni l'autre. */
    public static Optional<ComptesEnBase.TypeContact> typeDeContact(String identifiant) {
        if (EMAIL.matcher(identifiant).matches()) {
            return Optional.of(ComptesEnBase.TypeContact.EMAIL);
        }
        return ContactTelephone.international(identifiant).map(numero -> ComptesEnBase.TypeContact.TELEPHONE);
    }

    private synchronized Compte creer(String nom, String identifiant, String motDePasse, Role role) {
        String login = ContactTelephone.international(identifiant).orElse(identifiant);
        LecteurCompte.verifierMotDePasse(login, motDePasse);
        Optional<ComptesEnBase.TypeContact> type = typeDeContact(login);
        if (verification && type.isEmpty()) {
            throw new IllegalArgumentException("Indiquez une adresse e-mail (nom@exemple.tn) ou un numéro de téléphone "
                + "(par exemple 22 123 456 en Tunisie ou avec l’indicatif international).");
        }
        if (cleReservee(login) || base.pris(login)) {
            throw new IllegalArgumentException("Cet identifiant est déjà pris. Choisissez-en un autre.");
        }
        String contact = type.map(t -> t == ComptesEnBase.TypeContact.EMAIL ? login.toLowerCase(Locale.ROOT) : login).orElse(null);
        try {
            base.creer(login, nom, role, MotsDePasse.hacher(motDePasse), contact, type.orElse(null), !verification);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("Cet identifiant est déjà pris. Choisissez-en un autre.");
        }
        return new Compte(login, nom, role);
    }

    private static boolean cleReservee(String cle) {
        return DEMONSTRATION.stream().anyMatch(d -> d[0].equalsIgnoreCase(cle));
    }
}
