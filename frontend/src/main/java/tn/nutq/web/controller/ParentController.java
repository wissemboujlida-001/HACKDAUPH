package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.bouche.AccordsVideo;
import tn.nutq.web.bouche.VideosBouche;
import tn.nutq.web.model.Avancement;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.Inscription;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Reputation;
import tn.nutq.web.moteur.Parcours;
import tn.nutq.web.saisie.LecteurInscription;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.securite.AppareilEnfant;
import tn.nutq.web.service.AvisService;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.ProgrammeService;
import tn.nutq.web.service.ProgressionService;
import tn.nutq.web.service.PropositionService;
import tn.nutq.web.service.SuiviService;

import java.util.ArrayList;
import java.util.List;

/** Espace parents : chaque parent ne voit que ses enfants. Le rôle est contrôlé par AccesEspaces. */
@Controller
public class ParentController {

    /** Formule gratuite : langue et son que le parent peut demander à l'IA. */
    private static final List<String> SONS = List.of("fr-ch", "fr-s", "fr-r", "ar-ش", "ar-س");

    private final PatientService patients;
    private final SuiviService suivi;
    private final ProgressionService progressions;
    private final AvisService avis;
    private final ProgrammeService programmes;
    private final PropositionService propositions;
    private final AppareilEnfant appareil;
    private final AccordsVideo accords;
    private final VideosBouche videos;
    /** Présent quand le moteur IA est branché (nutq.moteur.actif=true) : séances par niveaux, son par son. */
    private final ObjectProvider<Parcours> parcours;

    public ParentController(PatientService patients, SuiviService suivi, ProgressionService progressions,
                            AvisService avis, ProgrammeService programmes, PropositionService propositions,
                            AppareilEnfant appareil, AccordsVideo accords, VideosBouche videos,
                            ObjectProvider<Parcours> parcours) {
        this.patients = patients;
        this.suivi = suivi;
        this.progressions = progressions;
        this.avis = avis;
        this.programmes = programmes;
        this.propositions = propositions;
        this.appareil = appareil;
        this.accords = accords;
        this.videos = videos;
        this.parcours = parcours;
    }

    /** Sans choix : l'enfant qui vient de jouer sur cet appareil, sinon le premier. */
    @GetMapping("/parents")
    public String avancement(@RequestParam(name = "enfant", required = false) String enfantId,
                             @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                             @SessionAttribute(name = AccesEspaces.JOUEUR, required = false) Patient joueur,
                             Model model) {
        List<Patient> enfants = patients.patientsDe(compte);
        model.addAttribute("enfants", enfants);
        model.addAttribute("compte", compte);
        if (enfants.isEmpty()) {
            return "parents/suivi";
        }
        Patient enfant = enfantId != null ? enfantDe(compte, enfantId)
            : enfants.stream().filter(e -> joueur != null && e.id().equals(joueur.id())).findFirst().orElse(enfants.get(0));
        model.addAttribute("enfant", enfant);
        model.addAttribute("avancement", Avancement.de(suivi.feedbacks(enfant.id())));
        model.addAttribute("progression", progressions.progression(enfant.id()));
        // Sa note et le lien pour donner un avis
        patients.orthophonistesDe(compte).stream().filter(o -> o.nom().equals(enfant.orthophoniste())).findFirst()
            .ifPresent(o -> model.addAttribute("reputation", new Reputation(o, avis.avis(o.id()))));
        if (!enfant.isSuivi()) {
            model.addAttribute("sons", sons());
            model.addAttribute("programmes", List.of(programmes.programme(enfant.id(), "fr"), programmes.programme(enfant.id(), "ar")));
            Parcours p = parcours.getIfAvailable();
            if (p != null) {
                model.addAttribute("niveaux", List.of(p.etat(enfant.id(), "fr"), p.etat(enfant.id(), "ar")));
            }
        } else {
            model.addAttribute("accordVideo", accords.date(enfant.id()).orElse(null));
            model.addAttribute("texteAccordVideo", AccordsVideo.TEXTE);
        }
        model.addAttribute("infos", suivi.infosParents(enfant.id()));
        model.addAttribute("bilansParents", suivi.bilansParents(enfant.id()));
        return "parents/suivi";
    }

    /** Étape 1 : l'enfant. Il reste en session jusqu'à la fin de l'inscription, jamais dans l'adresse. */
    @GetMapping("/parents/inscription")
    public String formulaireInscription() {
        return "parents/inscription";
    }

    /** orthophoniste : déjà choisi si le parent vient de la page de ses avis. Il a alors choisi Nutq Plus. */
    @PostMapping("/parents/inscription")
    public String decrireEnfant(@RequestParam("prenom") String prenom,
                                @RequestParam("nom") String nom,
                                @RequestParam("naissance") String naissance,
                                @RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                                HttpSession session, Model model) {
        try {
            session.setAttribute(AccesEspaces.INSCRIPTION,
                LecteurInscription.lireEnfant(prenom, nom, naissance, orthophonisteId));
            return "redirect:/parents/inscription/" + (orthophonisteId.isEmpty() ? "formule" : "orthophoniste");
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return formulaireInscription();
        }
    }

    /** Étape 2 : gratuite avec l'IA seule, ou payante avec un orthophoniste. */
    @GetMapping("/parents/inscription/formule")
    public String choixFormule(@SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                               Model model) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        model.addAttribute("enfant", inscription);
        return "parents/formule";
    }

    /** Formule gratuite : l'inscription se termine ici. */
    @PostMapping("/parents/inscription/formule")
    public String inscrireGratuitement(@RequestParam(name = "accord", defaultValue = "false") boolean accord,
                                       @SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                                       @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                       HttpSession session, Model model, RedirectAttributes messages) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        try {
            return terminer(patients.inscrire(compte, LecteurInscription.terminerSansOrthophoniste(inscription, accord)), session, messages);
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage());
            return choixFormule(inscription, model);
        }
    }

    private static String terminer(Patient enfant, HttpSession session, RedirectAttributes messages) {
        session.removeAttribute(AccesEspaces.INSCRIPTION);
        messages.addFlashAttribute("inscrit", true);
        messages.addAttribute("enfant", enfant.id());
        return "redirect:/parents";
    }

    /** Étape 3 de Nutq Plus : le classement des orthophonistes et leurs avis. */
    @GetMapping("/parents/inscription/orthophoniste")
    public String choixOrthophoniste(@SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                                     Model model) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        return pageChoix(inscription.prenom(), "/parents/inscription/orthophoniste", inscription.orthophonisteId(), model);
    }

    /** Même page pour une inscription et pour un enfant déjà inscrit avec la formule gratuite. */
    private String pageChoix(String prenom, String adresse, String choisi, Model model) {
        model.addAttribute("prenom", prenom);
        model.addAttribute("adresse", adresse);
        model.addAttribute("choisi", choisi);
        model.addAttribute("reputations", patients.orthophonistes().stream()
            .map(o -> new Reputation(o, avis.avis(o.id()))).sorted(Reputation.CLASSEMENT).toList());
        return "parents/choix";
    }

    @PostMapping("/parents/inscription/orthophoniste")
    public String inscrire(@RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                           @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                           @SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                           @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                           HttpSession session, Model model, RedirectAttributes messages) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        try {
            return terminer(patients.inscrire(compte,
                LecteurInscription.terminer(inscription, orthophonisteId, accord, patients.orthophonistes())), session, messages);
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage());
            return choixOrthophoniste(inscription, model);
        }
    }

    /** Un enfant de la formule gratuite passe à Nutq Plus. choisi : si le parent vient de la page d'un orthophoniste. */
    @GetMapping("/parents/enfants/{id}/orthophoniste")
    public String ajouterOrthophoniste(@PathVariable("id") String enfantId,
                                       @RequestParam(name = "choisi", defaultValue = "") String choisi,
                                       @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient enfant = enfantDe(compte, enfantId);
        if (enfant.isSuivi()) {
            return "redirect:/parents?enfant=" + enfant.id();
        }
        model.addAttribute("dejaInscrit", true);
        return pageChoix(enfant.prenom(), "/parents/enfants/" + enfant.id() + "/orthophoniste", choisi, model);
    }

    @PostMapping("/parents/enfants/{id}/orthophoniste")
    public String changerDeFormule(@PathVariable("id") String enfantId,
                                   @RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                                   @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                                   @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                   Model model, RedirectAttributes messages) {
        Patient enfant = enfantDe(compte, enfantId);
        try {
            LecteurInscription.verifierChoix(orthophonisteId, accord, patients.orthophonistes());
            patients.choisirOrthophoniste(compte, enfant.id(), orthophonisteId);
            messages.addFlashAttribute("suivi", true);
            return "redirect:/parents?enfant=" + enfant.id();
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage());
            return ajouterOrthophoniste(enfantId, orthophonisteId, compte, model);
        }
    }

    /** Formule gratuite : le parent choisit le son, l'IA propose les mots et les phrases de la prochaine séance. */
    @PostMapping("/parents/enfants/{id}/seance")
    public String preparerSeance(@PathVariable("id") String enfantId, @RequestParam("son") String choix,
                                 @SessionAttribute(AccesEspaces.COMPTE) Compte compte, RedirectAttributes messages) {
        Patient enfant = enfantDe(compte, enfantId);
        if (enfant.isSuivi() || !sons().contains(choix)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND); // les mots d'un enfant suivi viennent de son orthophoniste
        }
        messages.addFlashAttribute("sonChoisi", choix);
        String langue = choix.substring(0, 2);
        String son = choix.substring(3);
        Parcours p = parcours.getIfAvailable();
        if (p != null && p.choixDesParents().contains(choix)) {
            // Moteur IA branché : l'enfant commence ce son au niveau 1, puis monte de niveau en réussissant
            p.choisirSon(enfant.id(), langue, son);
            messages.addFlashAttribute("seancePrete", true);
            return "redirect:/parents?enfant=" + enfant.id() + "#seance";
        }
        List<String> lignes = new ArrayList<>(propositions.proposer(langue, son, "mots"));
        lignes.addAll(propositions.proposer(langue, son, "phrases"));
        try {
            programmes.enregistrer(enfant.id(), LecteurProgramme.lire(langue, son, String.join("\n", lignes)));
            messages.addFlashAttribute("seancePrete", true);
        } catch (IllegalArgumentException e) {
            messages.addFlashAttribute("erreurSeance", true); // rien à proposer, ou trop de lignes
        }
        return "redirect:/parents?enfant=" + enfant.id() + "#seance";
    }

    /**
     * Nutq Plus : le parent donne ou retire son accord pour filmer la bouche de l'enfant pendant les exercices.
     * Retirer l'accord supprime aussitôt toutes les vidéos de l'enfant.
     */
    @PostMapping("/parents/enfants/{id}/video-bouche")
    public String accordVideo(@PathVariable("id") String enfantId,
                              @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                              @SessionAttribute(AccesEspaces.COMPTE) Compte compte, RedirectAttributes messages) {
        Patient enfant = enfantDe(compte, enfantId);
        if (!enfant.isSuivi()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND); // fait partie de Nutq Plus
        }
        if (accord) {
            accords.donner(enfant.id());
        } else {
            accords.retirer(enfant.id());
            videos.supprimer(enfant.id());
        }
        messages.addFlashAttribute("accordVideoChange", true);
        return "redirect:/parents?enfant=" + enfant.id() + "#video-bouche";
    }

    /** Sons que le parent peut choisir : ceux du moteur IA s'il est branché. */
    private List<String> sons() {
        Parcours p = parcours.getIfAvailable();
        List<String> duMoteur = p == null ? List.of() : p.choixDesParents();
        return duMoteur.isEmpty() ? SONS : duMoteur;
    }

    /** L'orthophoniste a déjà créé la fiche : le parent la rejoint avec le code reçu au cabinet. */
    @GetMapping("/parents/code")
    public String formulaireCode() {
        return "parents/code";
    }

    @PostMapping("/parents/code")
    public String rejoindre(@RequestParam("code") String code,
                            @RequestParam("naissance") String naissance,
                            @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                            @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                            Model model, RedirectAttributes messages) {
        try {
            LecteurInscription.verifierAccord(accord);
            Patient enfant = patients.rejoindre(compte, code, LecteurInscription.lireDate(naissance));
            messages.addFlashAttribute("inscrit", true);
            messages.addAttribute("enfant", enfant.id());
            return "redirect:/parents";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return formulaireCode();
        }
    }

    /** Le parent ouvre l'espace enfant sans écrire l'identifiant. AccesEspaces le déconnecte en ouvrant la carte. */
    @PostMapping("/parents/jouer")
    public String faireJouer(@RequestParam("enfant") String enfantId,
                             @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                             HttpServletRequest requete, HttpServletResponse reponse) {
        appareil.commencer(enfantDe(compte, enfantId), requete, reponse);
        return "redirect:/enfant";
    }

    private Patient enfantDe(Compte compte, String enfantId) {
        return patients.trouver(compte, enfantId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
