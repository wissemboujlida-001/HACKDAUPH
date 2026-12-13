package tn.nutq.web.demo;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import tn.nutq.web.compte.DemonstrationLocale;
import tn.nutq.web.compte.OrthophonistesEnBase;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.PaiementPlus;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.sauvegarde.Sauvegardes;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.TarifPlus;

import java.io.Serializable;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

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
            List.of("Articulation", "Problèmes de lecture"), List.of("Arabe", "Français"),
            "Je travaille surtout avec des enfants qui parlent arabe et français. J'avance par le jeu, et je donne aux parents un petit exercice à faire à la maison.")),
        fiche("o2", KARIM, "orthophoniste2", new ProfilOrthophoniste("Sousse", 2019, "Licence en orthophonie",
            List.of("Retard de langage", "Bégaiement"), List.of("Arabe", "Français"),
            "J'accompagne les enfants qui parlent peu ou qui bégaient, avec un point régulier avec la famille.")),
        fiche("o3", "Dr. Sonia Mejri", "sans compte 3", new ProfilOrthophoniste("Sfax", 2006, "Master en sciences du langage",
            List.of("Articulation"), List.of("Arabe", "Français", "Anglais"),
            "Spécialisée dans le suivi des enfants sourds ou malentendants.")),
        fiche("o4", "Dr. Hatem Jlassi", "sans compte 4", new ProfilOrthophoniste("Bizerte", 2024, "Licence en orthophonie",
            List.of("Articulation"), List.of("Arabe", "Français"),
            "Jeune praticien, j'ai des rendez-vous disponibles le soir et le samedi."))));

    private static Fiche fiche(String id, String nom, String compte, ProfilOrthophoniste profil) {
        return new Fiche(new Orthophoniste(id, nom, profil, true), compte);
    }

    /** Ce qui est gardé dans la base : les dossiers et le dernier numéro de patient donné. */
    private record Etat(List<Dossier> dossiers, int dernierNumero, List<PaiementPlus> paiements) implements Serializable {
    }

    private static final String CLE = "patients";

    /** null si la base de données n'est pas utilisée (nutq.comptes.base=false) : tout reste en mémoire. */
    private final OrthophonistesEnBase base;
    private final Sauvegardes sauvegardes;
    private final TarifPlus tarif;
    private List<PaiementPlus> paiements = List.of();

    public PatientDemo(ObjectProvider<OrthophonistesEnBase> base, ObjectProvider<Sauvegardes> sauvegardes, TarifPlus tarif, Environment environnement) {
        this.tarif = tarif;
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
                if (garde.get().paiements() != null) {
                    paiements = garde.get().paiements();
                }
            }
            if (migrerCodesEnfant(DemonstrationLocale.comptesActifs(environnement)) || garde.isEmpty()) {
                garderDossiers(dossiers, paiements);
            }
        } else {
            migrerCodesEnfant(DemonstrationLocale.comptesActifs(environnement));
        }
    }

    /** Appelé après chaque changement des dossiers, sous le verrou de l'objet. */
    private void garderDossiers(List<Dossier> nouveauxDossiers, List<PaiementPlus> nouveauxPaiements) {
        if (sauvegardes != null) {
            sauvegardes.ecrire(CLE, new Etat(nouveauxDossiers, dernierNumero, nouveauxPaiements));
        }
    }

    private PaiementPlus paiementPour(Patient patient, String cabinet) {
        if (cabinet.isEmpty() || !tarif.disponible()) {
            return null;
        }
        return PaiementPlus.confirmer(patient, cabinet, tarif.montantMillimes());
    }

    /** L'invitation et l'origine de la formule sont publiées ensemble après l'écriture en base. */
    private void modifierDossiers(Consumer<List<Dossier>> modifier, PaiementPlus paiement) {
        List<Dossier> nouveauxDossiers = new ArrayList<>(dossiers);
        modifier.accept(nouveauxDossiers);
        List<PaiementPlus> historique = paiements;
        if (paiement != null) {
            historique = new ArrayList<>(paiements);
            historique.add(paiement);
        }
        garderDossiers(nouveauxDossiers, historique);
        dossiers = nouveauxDossiers;
        paiements = historique;
    }

    private void garder(Fiche fiche) {
        if (base != null) {
            base.enregistrer(new OrthophonistesEnBase.Fiche(fiche.orthophoniste(), fiche.compte()));
        }
    }

    private final SecureRandom hasard = new SecureRandom();
    private int dernierNumero = 4;
    private List<Dossier> dossiers = new ArrayList<>(List.of(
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
    public synchronized List<PaiementPlus> paiementsDe(Compte orthophoniste) {
        if (orthophoniste.role() != Compte.Role.ORTHOPHONISTE) {
            return List.of();
        }
        List<PaiementPlus> historique = new ArrayList<>();
        for (PaiementPlus paiement : paiements) {
            if (paiement.compteOrthophoniste().equals(orthophoniste.identifiant())) {
                historique.add(paiement);
            }
        }
        Collections.reverse(historique);
        return List.copyOf(historique);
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
        Patient patient = creer(i, i.orthophonisteId().isEmpty() ? null : Patient.OriginePlus.PLATEFORME);
        String cabinet = i.orthophonisteId().isEmpty() ? "" : ficheDe(i.orthophonisteId()).compte();
        PaiementPlus paiement = paiementPour(patient, cabinet);
        modifierDossiers(liste -> liste.add(new Dossier(patient, parent.identifiant(), cabinet)), paiement);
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
        Patient suivi = p.activerPlus(fiche.orthophoniste().nom(), Patient.OriginePlus.PLATEFORME);
        modifierDossiers(liste -> liste.set(liste.indexOf(dossier), new Dossier(suivi, dossier.parent(), fiche.compte())),
            paiementPour(suivi, fiche.compte()));
        return suivi;
    }

    @Override
    public synchronized Patient ajouter(Compte orthophoniste, Inscription i) {
        refuserDoublon(orthophoniste, i.prenom(), i.naissance(), " est déjà dans votre liste.");
        Patient patient = creer(i, null);
        modifierDossiers(liste -> liste.add(new Dossier(patient, "", orthophoniste.identifiant(), nouveauCode())), null);
        return patient;
    }

    @Override
    public synchronized Optional<String> codeParent(String patientId) {
        return dossiers.stream().filter(d -> d.patient().id().equals(patientId) && d.code() != null).map(Dossier::code).findFirst();
    }

    @Override
    public synchronized Patient previsualiserInvitation(Compte parent, String code, LocalDate naissance) {
        return invitation(parent, code, naissance).patient();
    }

    private Dossier invitation(Compte parent, String code, LocalDate naissance) {
        String propre = code.toUpperCase().replaceAll("[^A-Z0-9]", "");
        Dossier dossier = dossiers.stream()
            .filter(d -> d.code() != null && d.code().replace("-", "").equals(propre) && d.patient().naissance().equals(naissance))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Le code et la date de naissance ne correspondent pas. Vérifiez les deux."));
        Patient patient = dossier.patient();
        refuserDoublon(parent, patient.prenom(), naissance, " est déjà inscrit sur votre compte.");
        return dossier;
    }

    @Override
    public synchronized Patient rejoindre(Compte parent, String code, LocalDate naissance) {
        Dossier dossier = invitation(parent, code, naissance);
        Patient patient = dossier.patient().activerPlus(dossier.patient().orthophoniste(), Patient.OriginePlus.CABINET);
        modifierDossiers(liste -> liste.set(liste.indexOf(dossier), new Dossier(patient, parent.identifiant(), dossier.orthophoniste())),
            paiementPour(patient, dossier.orthophoniste()));
        return patient;
    }

    @Override
    public synchronized void annulerAjout(Compte orthophoniste, String patientId) {
        dossiers.stream().filter(d -> d.patient().id().equals(patientId) && d.code() != null
            && d.orthophoniste().equals(orthophoniste.identifiant())).findFirst()
            .ifPresent(d -> modifierDossiers(liste -> liste.remove(d), null));
    }

    private void refuserDoublon(Compte compte, String prenom, LocalDate naissance, String message) {
        if (patientsDe(compte).stream().anyMatch(p -> p.prenom().equalsIgnoreCase(prenom) && p.naissance().equals(naissance))) {
            throw new IllegalArgumentException(prenom + message);
        }
    }

    private Patient creer(Inscription i, Patient.OriginePlus origine) {
        String orthophoniste = i.orthophonisteId().isEmpty() ? "" : ficheDe(i.orthophonisteId()).orthophoniste().nom();
        return new Patient("p" + ++dernierNumero, nouvelIdentifiant(), i.prenom(), i.nom(), i.naissance(), orthophoniste, origine);
    }

    /** Remplace les anciens codes à quatre chiffres en gardant les dossiers, séances et accords. */
    private boolean migrerCodesEnfant(boolean demonstration) {
        boolean modifie = false;
        for (int i = 0; i < dossiers.size(); i++) {
            Dossier dossier = dossiers.get(i);
            Patient patient = dossier.patient();
            if (!patient.identifiant().matches("[a-z]+-[0-9]{4}")) {
                continue;
            }
            if (demonstration && List.of(YOUSSEF, LINA, ADAM, NOUR).stream()
                    .anyMatch(exemple -> exemple.id().equals(patient.id()) && exemple.identifiant().equals(patient.identifiant()))) {
                continue;
            }
            Patient renouvele = new Patient(patient.id(), nouvelIdentifiant(), patient.prenom(), patient.nom(),
                patient.naissance(), patient.orthophoniste(), patient.originePlus());
            dossiers.set(i, new Dossier(renouvele, dossier.parent(), dossier.orthophoniste(), dossier.code()));
            modifie = true;
        }
        return modifie;
    }

    private String nouvelIdentifiant() {
        String identifiant;
        do {
            identifiant = codeAleatoire(12);
        } while (identifiantPris(identifiant));
        return identifiant;
    }

    /** Compte aussi les patients qui attendent leur parent, que parIdentifiant ne trouve pas. */
    private boolean identifiantPris(String identifiant) {
        return dossiers.stream().anyMatch(d -> d.patient().identifiant().equals(identifiant));
    }

    /** Huit signes au hasard, par exemple 7K4P-92XM. */
    private String nouveauCode() {
        return codeAleatoire(8);
    }

    private String codeAleatoire(int longueur) {
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < longueur; i++) {
            if (i > 0 && i % 4 == 0) {
                code.append('-');
            }
            code.append(SIGNES_CODE.charAt(hasard.nextInt(SIGNES_CODE.length())));
        }
        return code.toString();
    }
}
