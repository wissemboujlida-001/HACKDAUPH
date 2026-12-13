package tn.nutq.web.demo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.compte.OrthophonistesEnBase;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.service.PatientService;

import java.io.Serializable;
import java.security.SecureRandom;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Les enfants, reliés à leur parent et à leur orthophoniste, gardés dans la base de données (Sauvegardes),
 * avec quatre patients inventés au premier démarrage. Les fiches des orthophonistes ont leur propre table
 * (OrthophonistesEnBase) : un orthophoniste qui crée son compte et remplit son profil reste proposé aux parents.
 */
@Service
@Profile("!backend")
public class PatientDemo implements PatientService {

    static final String AMEL = "Dr. Amel Ben Ali";
    static final String KARIM = "Dr. Karim Trabelsi";

    static final Patient YOUSSEF = new Patient("p1", "youssef-2741", "Youssef", "Gharbi", LocalDate.of(2018, 3, 14), AMEL);
    static final Patient LINA = new Patient("p2", "lina-5308", "Lina", "Mansour", LocalDate.of(2019, 9, 2), AMEL);
    static final Patient ADAM = new Patient("p3", "adam-9162", "Adam", "Mansour", LocalDate.of(2017, 1, 25), AMEL);
    static final Patient NOUR = new Patient("p4", "nour-6475", "Nour", "Jaziri", LocalDate.of(2018, 11, 8), KARIM);

    /**
     * Relie un patient aux identifiants de connexion de son parent et de son orthophoniste.
     * code : null si le patient n'attend pas son parent.
     */
    private record Dossier(Patient patient, String parent, String orthophoniste, String code) implements Serializable {
        Dossier(Patient patient, String parent, String orthophoniste) {
            this(patient, parent, orthophoniste, null);
        }
    }

    /** Sans 0, O, 1, I ni L, faciles à confondre quand on recopie un code. */
    private static final String SIGNES_CODE = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";

    /** Relie la fiche publique d'un orthophoniste à son identifiant de connexion. */
    private record Fiche(Orthophoniste orthophoniste, String compte) {
    }

    /** Profils inventés. Les deux derniers n'ont pas de compte : une espace est interdite dans un identifiant. */
    private final List<Fiche> fiches = new ArrayList<>(List.of(
        fiche("o1", AMEL, "orthophoniste", new ProfilOrthophoniste("Tunis", 2012, "Licence en orthophonie",
            List.of("Articulation", "Problèmes de lecture", "Bilinguisme"), List.of("Arabe", "Français"),
            "Je travaille surtout avec des enfants qui parlent arabe et français. J'avance par le jeu, et je donne aux parents un petit exercice à faire à la maison.")),
        fiche("o2", KARIM, "orthophoniste2", new ProfilOrthophoniste("Sousse", 2019, "Licence en orthophonie",
            List.of("Retard de langage", "Bégaiement"), List.of("Arabe", "Français"),
            "J'accompagne les enfants qui parlent peu ou qui bégaient, avec un point régulier avec la famille.")),
        fiche("o3", "Dr. Sonia Mejri", "sans compte 3", new ProfilOrthophoniste("Sfax", 2006, "Master en sciences du langage",
            List.of("Articulation", "Surdité"), List.of("Arabe", "Français", "Anglais"),
            "Spécialisée dans le suivi des enfants sourds ou malentendants.")),
        fiche("o4", "Dr. Hatem Jlassi", "sans compte 4", new ProfilOrthophoniste("Bizerte", 2024, "Licence en orthophonie",
            List.of("Articulation", "Autisme"), List.of("Arabe", "Français"),
            "Jeune praticien, j'ai des rendez-vous disponibles le soir et le samedi."))));

    private static Fiche fiche(String id, String nom, String compte, ProfilOrthophoniste profil) {
        return new Fiche(new Orthophoniste(id, nom, profil, true), compte);
    }

    /** Ce qui est gardé dans la base : les dossiers et le dernier numéro de patient donné. */
    private record Etat(List<Dossier> dossiers, int dernierNumero) implements Serializable {
    }

    private static final String CLE = "patients";

    /** null si la base de données n'est pas utilisée (nutq.comptes.base=false) : tout reste en mémoire. */
    private final OrthophonistesEnBase base;
    private final Sauvegardes sauvegardes;

    public PatientDemo(ObjectProvider<OrthophonistesEnBase> base, ObjectProvider<Sauvegardes> sauvegardes) {
        this.base = base.getIfAvailable();
        if (this.base != null) {
            fiches.forEach(f -> this.base.ajouterSiAbsente(new OrthophonistesEnBase.Fiche(f.orthophoniste(), f.compte())));
            fiches.clear();
            this.base.toutes().forEach(f -> fiches.add(new Fiche(f.orthophoniste(), f.compte())));
        }
        this.sauvegardes = sauvegardes.getIfAvailable();
        if (this.sauvegardes != null) {
            Optional<Etat> garde = this.sauvegardes.lire(CLE, Etat.class);
            if (garde.isPresent()) {
                dossiers.clear();
                dossiers.addAll(garde.get().dossiers());
                dernierNumero = garde.get().dernierNumero();
            } else {
                garderDossiers();
            }
        }
    }

    /** Appelé après chaque changement des dossiers, sous le verrou de l'objet. */
    private void garderDossiers() {
        if (sauvegardes != null) {
            sauvegardes.ecrire(CLE, new Etat(new ArrayList<>(dossiers), dernierNumero));
        }
    }

    private void garder(Fiche fiche) {
        if (base != null) {
            base.enregistrer(new OrthophonistesEnBase.Fiche(fiche.orthophoniste(), fiche.compte()));
        }
    }

    private final SecureRandom hasard = new SecureRandom();
    private int dernierNumero = 4;
    private final List<Dossier> dossiers = new ArrayList<>(List.of(
        new Dossier(YOUSSEF, "parent", "orthophoniste"),
        new Dossier(LINA, "parent2", "orthophoniste"),
        new Dossier(ADAM, "parent2", "orthophoniste"),
        new Dossier(NOUR, "", "orthophoniste2")));

    @Override
    public synchronized List<Patient> patientsDe(Compte compte) {
        return dossiers.stream()
            .filter(d -> compte.identifiant().equals(compte.role() == Compte.Role.PARENT ? d.parent() : d.orthophoniste()))
            .map(Dossier::patient)
            .toList();
    }

    @Override
    public synchronized Optional<Patient> parIdentifiant(String identifiant) {
        return dossiers.stream().filter(d -> d.code() == null).map(Dossier::patient)
            .filter(p -> p.identifiant().equalsIgnoreCase(identifiant)).findFirst();
    }

    @Override
    public synchronized List<Orthophoniste> orthophonistes() {
        return fiches.stream().map(Fiche::orthophoniste).toList();
    }

    @Override
    public synchronized List<Orthophoniste> orthophonistesDe(Compte compte) {
        boolean parent = compte.role() == Compte.Role.PARENT;
        return fiches.stream()
            .filter(f -> parent
                ? dossiers.stream().anyMatch(d -> d.parent().equals(compte.identifiant()) && d.orthophoniste().equals(f.compte()))
                : f.compte().equals(compte.identifiant()))
            .map(Fiche::orthophoniste)
            .toList();
    }

    @Override
    public synchronized void enregistrerProfil(Compte compte, ProfilOrthophoniste profil) {
        for (int i = 0; i < fiches.size(); i++) {
            Orthophoniste ancien = fiches.get(i).orthophoniste();
            if (fiches.get(i).compte().equals(compte.identifiant())) {
                boolean memeParcours = ancien.profil().debut() == profil.debut() && ancien.profil().diplome().equals(profil.diplome());
                fiches.set(i, new Fiche(new Orthophoniste(ancien.id(), ancien.nom(), profil, ancien.verifie() && memeParcours), compte.identifiant()));
                garder(fiches.get(i));
                return;
            }
        }
        fiches.add(new Fiche(new Orthophoniste(nouvelId(), compte.nom(), profil, false), compte.identifiant()));
        garder(fiches.get(fiches.size() - 1));
    }

    /** o1, o2… : le numéro suivant le plus grand déjà pris. */
    private String nouvelId() {
        int plusGrand = fiches.stream().map(f -> f.orthophoniste().id())
            .filter(id -> id.matches("o\\d{1,9}")).mapToInt(id -> Integer.parseInt(id.substring(1))).max().orElse(0);
        return "o" + (plusGrand + 1);
    }

    private Fiche ficheDe(String orthophonisteId) {
        return fiches.stream().filter(f -> f.orthophoniste().id().equals(orthophonisteId)).findFirst().orElseThrow();
    }

    @Override
    public synchronized Patient inscrire(Compte parent, Inscription i) {
        refuserDoublon(parent, i.prenom(), i.naissance(), " est déjà inscrit.");
        Patient patient = creer(i);
        dossiers.add(new Dossier(patient, parent.identifiant(), i.orthophonisteId().isEmpty() ? "" : ficheDe(i.orthophonisteId()).compte()));
        garderDossiers();
        return patient;
    }

    @Override
    public synchronized Patient choisirOrthophoniste(Compte parent, String patientId, String orthophonisteId) {
        Dossier dossier = dossiers.stream()
            .filter(d -> d.patient().id().equals(patientId) && d.parent().equals(parent.identifiant()) && !d.patient().isSuivi())
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Cet enfant est déjà suivi par un orthophoniste."));
        Patient p = dossier.patient();
        Fiche fiche = ficheDe(orthophonisteId);
        Patient suivi = new Patient(p.id(), p.identifiant(), p.prenom(), p.nom(), p.naissance(), fiche.orthophoniste().nom());
        dossiers.set(dossiers.indexOf(dossier), new Dossier(suivi, dossier.parent(), fiche.compte()));
        garderDossiers();
        return suivi;
    }

    @Override
    public synchronized Patient ajouter(Compte orthophoniste, Inscription i) {
        refuserDoublon(orthophoniste, i.prenom(), i.naissance(), " est déjà dans votre liste.");
        Patient patient = creer(i);
        dossiers.add(new Dossier(patient, "", orthophoniste.identifiant(), nouveauCode()));
        garderDossiers();
        return patient;
    }

    @Override
    public synchronized Optional<String> codeParent(String patientId) {
        return dossiers.stream().filter(d -> d.patient().id().equals(patientId) && d.code() != null).map(Dossier::code).findFirst();
    }

    @Override
    public synchronized Patient rejoindre(Compte parent, String code, LocalDate naissance) {
        String propre = code.toUpperCase().replaceAll("[^A-Z0-9]", "");
        Dossier dossier = dossiers.stream()
            .filter(d -> d.code() != null && d.code().replace("-", "").equals(propre) && d.patient().naissance().equals(naissance))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Le code et la date de naissance ne correspondent pas. Vérifiez les deux."));
        Patient patient = dossier.patient();
        refuserDoublon(parent, patient.prenom(), naissance, " est déjà inscrit sur votre compte.");
        dossiers.set(dossiers.indexOf(dossier), new Dossier(patient, parent.identifiant(), dossier.orthophoniste()));
        garderDossiers();
        return patient;
    }

    @Override
    public synchronized void annulerAjout(Compte orthophoniste, String patientId) {
        if (dossiers.removeIf(d -> d.patient().id().equals(patientId) && d.code() != null
            && d.orthophoniste().equals(orthophoniste.identifiant()))) {
            garderDossiers();
        }
    }

    private void refuserDoublon(Compte compte, String prenom, LocalDate naissance, String message) {
        if (patientsDe(compte).stream().anyMatch(p -> p.prenom().equalsIgnoreCase(prenom) && p.naissance().equals(naissance))) {
            throw new IllegalArgumentException(prenom + message);
        }
    }

    private Patient creer(Inscription i) {
        String orthophoniste = i.orthophonisteId().isEmpty() ? "" : ficheDe(i.orthophonisteId()).orthophoniste().nom();
        return new Patient("p" + ++dernierNumero, nouvelIdentifiant(i.prenom()), i.prenom(), i.nom(), i.naissance(), orthophoniste);
    }

    /** Prénom sans accent suivi de quatre chiffres, par exemple lina-5308. Un prénom en arabe donne enfant-5308. */
    private String nouvelIdentifiant(String prenom) {
        String base = Normalizer.normalize(prenom, Normalizer.Form.NFD).toLowerCase().replaceAll("[^a-z]", "");
        String identifiant;
        do {
            identifiant = (base.isEmpty() ? "enfant" : base) + "-" + (1000 + hasard.nextInt(9000));
        } while (identifiantPris(identifiant));
        return identifiant;
    }

    /** Compte aussi les patients qui attendent leur parent, que parIdentifiant ne trouve pas. */
    private boolean identifiantPris(String identifiant) {
        return dossiers.stream().anyMatch(d -> d.patient().identifiant().equals(identifiant));
    }

    /** Huit signes au hasard, par exemple 7K4P-92XM. */
    private String nouveauCode() {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 8; i++) {
            code.append(i == 4 ? "-" : "").append(SIGNES_CODE.charAt(hasard.nextInt(SIGNES_CODE.length())));
        }
        return code.toString();
    }
}
