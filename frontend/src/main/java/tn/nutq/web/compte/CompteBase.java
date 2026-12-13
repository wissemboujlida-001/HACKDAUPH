package tn.nutq.web.compte;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Compte.Role;
import tn.nutq.web.service.CompteService;

import java.util.List;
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
    /** + facultatif puis 8 à 15 chiffres, par exemple +21622123456 ou 22123456. */
    private static final Pattern TELEPHONE = Pattern.compile("\\+?[0-9]{8,15}");

    /** cle du compte, et nom affiché. Les patients de démonstration sont reliés à ces clés. */
    private static final List<String[]> DEMONSTRATION = List.of(
        new String[]{"parent", "Parent de Youssef", "PARENT"},
        new String[]{"parent2", "Parent de Lina et Adam", "PARENT"},
        new String[]{"orthophoniste", "Dr. Amel Ben Ali", "ORTHOPHONISTE"},
        new String[]{"orthophoniste2", "Dr. Karim Trabelsi", "ORTHOPHONISTE"});

    private final ComptesEnBase base;
    private final boolean verification;

    public CompteBase(ComptesEnBase base, Environment reglages,
                      @Value("${nutq.verification.active:false}") boolean verification) {
        this.base = base;
        this.verification = verification;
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
            .filter(l -> l.verifie() && MotsDePasse.verifier(motDePasse, l.motDePasse()))
            .map(ComptesEnBase.Ligne::compte);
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
        return TELEPHONE.matcher(identifiant).matches() ? Optional.of(ComptesEnBase.TypeContact.TELEPHONE) : Optional.empty();
    }

    private synchronized Compte creer(String nom, String identifiant, String motDePasse, Role role) {
        Optional<ComptesEnBase.TypeContact> type = typeDeContact(identifiant);
        if (verification && type.isEmpty()) {
            throw new IllegalArgumentException("Indiquez une adresse e-mail (nom@exemple.tn) ou un numéro de téléphone "
                + "sans espace (+21622123456) : nous y envoyons un code pour vérifier votre compte.");
        }
        if (base.pris(identifiant)) {
            throw new IllegalArgumentException("Cet identifiant est déjà pris. Choisissez-en un autre.");
        }
        String contact = type.map(t -> t == ComptesEnBase.TypeContact.EMAIL ? identifiant.toLowerCase() : identifiant).orElse(null);
        base.creer(identifiant, nom, role, MotsDePasse.hacher(motDePasse), contact, type.orElse(null), !verification);
        return new Compte(identifiant, nom, role);
    }
}
