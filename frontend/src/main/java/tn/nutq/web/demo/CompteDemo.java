package tn.nutq.web.demo;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import tn.nutq.web.compte.DemonstrationLocale;
import tn.nutq.web.compte.MotsDePasse;
import tn.nutq.web.saisie.LecteurCompte;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Compte.Role;
import tn.nutq.web.service.CompteService;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * DÉMO : comptes écrits en clair dans application.properties, et comptes créés sur le site,
 * gardés en mémoire jusqu'au redémarrage. Ne pas utiliser avec de vraies données.
 */
@Service
@Profile("!backend")
@ConditionalOnProperty(name = "nutq.comptes.base", havingValue = "false")
public class CompteDemo implements CompteService {

    private record Acces(Compte compte, String identifiant, String empreinte) {
    }

    private final List<Acces> acces = new ArrayList<>();

    public CompteDemo(Environment reglages) {
        if (!DemonstrationLocale.comptesActifs(reglages)) {
            throw new IllegalStateException("Les comptes en mémoire nécessitent une démonstration locale explicitement activée.");
        }
        List.of(
            new Compte("parent", "Parent de Youssef", Role.PARENT),
            new Compte("parent2", "Parent de Lina et Adam", Role.PARENT),
            new Compte("orthophoniste", PatientDemo.AMEL, Role.ORTHOPHONISTE),
            new Compte("orthophoniste2", PatientDemo.KARIM, Role.ORTHOPHONISTE)
        ).forEach(c -> acces.add(new Acces(c, reglage(reglages, c, "identifiant"), MotsDePasse.hacher(reglage(reglages, c, "mot-de-passe")))));
    }

    @Override
    public synchronized Optional<Compte> verifier(String identifiant, String motDePasse) {
        return acces.stream()
            .filter(a -> a.identifiant().equalsIgnoreCase(identifiant) && MotsDePasse.verifier(motDePasse, a.empreinte()))
            .map(Acces::compte)
            .findFirst();
    }

    @Override
    public Compte creerParent(String nom, String identifiant, String motDePasse) {
        return creer(nom, identifiant, motDePasse, Role.PARENT);
    }

    @Override
    public Compte creerOrthophoniste(String nom, String identifiant, String motDePasse) {
        return creer(nom, identifiant, motDePasse, Role.ORTHOPHONISTE);
    }

    private synchronized Compte creer(String nom, String identifiant, String motDePasse, Role role) {
        LecteurCompte.verifierMotDePasse(identifiant, motDePasse);
        // compte().identifiant() compte aussi : PatientDemo s'en sert pour relier les patients
        if (acces.stream().anyMatch(a -> a.identifiant().equalsIgnoreCase(identifiant)
            || a.compte().identifiant().equalsIgnoreCase(identifiant))) {
            throw new IllegalArgumentException("Cet identifiant est déjà pris. Choisissez-en un autre.");
        }
        Compte compte = new Compte(identifiant, nom, role);
        acces.add(new Acces(compte, identifiant, MotsDePasse.hacher(motDePasse)));
        return compte;
    }

    /** nutq.demo.parent.mot-de-passe, par exemple. */
    private static String reglage(Environment reglages, Compte compte, String nom) {
        return reglages.getRequiredProperty("nutq.demo." + compte.identifiant() + "." + nom);
    }
}
