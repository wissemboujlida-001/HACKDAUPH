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
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.ProfilOrthophoniste;
import tn.nutq.web.model.Recommandation;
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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Espace parents : chaque parent ne voit que ses enfants. Le rôle est contrôlé par AccesEspaces. */
@Controller
public class ParentController {

    private static final String INVITATION = "invitationCabinet";
    private record Invitation(String parent, String code, LocalDate naissance, String patientId) { }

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
        Parcours p = parcours.getIfAvailable();
        if (p != null) {
            model.addAttribute("typeExercices", p.type(enfant.id()));
            // Les mots écrits par l'orthophoniste passent avant ce choix
            model.addAttribute("motsDeLOrthophoniste", List.of("fr", "ar").stream().filter(l -> !p.suit(enfant.id(), l))
                .map(l -> "ar".equals(l) ? "en arabe" : "en français").collect(Collectors.joining(" et ")));
        }
        if (!enfant.isSuivi()) {
            model.addAttribute("sons", sons());
            model.addAttribute("programmes", List.of(programmes.programme(enfant.id(), "fr"), programmes.programme(enfant.id(), "ar")));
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

    /**
     * Étape 3 de Nutq Plus : les orthophonistes classés par recommandation, avec leurs avis.
     * langue, ville, besoin : ce qui compte pour l'enfant, choisi sur la page (absent à la première visite).
     */
    @GetMapping("/parents/inscription/orthophoniste")
    public String choixOrthophoniste(@SessionAttribute(name = AccesEspaces.INSCRIPTION, required = false) Inscription inscription,
                                     @RequestParam(name = "langue", required = false) String langue,
                                     @RequestParam(name = "ville", required = false) List<String> villes,
                                     @RequestParam(name = "besoin", required = false) String besoin,
                                     Model model) {
        if (inscription == null) {
            return "redirect:/parents/inscription";
        }
        return pageChoix(inscription.prenom(), "/parents/inscription/orthophoniste", inscription.orthophonisteId(),
            langue, villes, besoin, "", model);
    }

    /**
     * Même page pour une inscription et pour un enfant déjà inscrit avec la formule gratuite.
     * langueEnfant : langue de ses dernières séances, proposée tant que le parent n'en choisit pas une autre.
     */
    private String pageChoix(String prenom, String adresse, String choisi, String langue, List<String> villes, String besoin,
                             String langueEnfant, Model model) {
        List<Orthophoniste> proposes = patients.orthophonistes();
        String langueProposee = langueEnfant.isEmpty() ? Recommandation.LANGUE_PAR_DEFAUT : langueEnfant;
        String besoinPropose = Recommandation.BESOIN_PAR_DEFAUT;
        // Le parent vient de la page d'un orthophoniste : les critères proposés au départ ne doivent pas le cacher
        ProfilOrthophoniste profil = proposes.stream().filter(o -> o.id().equals(choisi)).findFirst()
            .map(Orthophoniste::profil).orElse(null);
        if (profil != null) {
            langueProposee = parmi(langueProposee, ProfilOrthophoniste.LANGUES_PARENTS, profil.langues());
            besoinPropose = parmi(besoinPropose, ProfilOrthophoniste.BESOINS_PARENTS, profil.specialites());
        }
        Recommandation.Criteres criteres = Recommandation.Criteres.lire(
            langue != null && ProfilOrthophoniste.LANGUES_PARENTS.contains(langue) ? langue : langueProposee, villes,
            besoin != null && ProfilOrthophoniste.BESOINS_PARENTS.contains(besoin) ? besoin : besoinPropose);
        List<Recommandation> classement = Recommandation.classer(
            proposes.stream().map(o -> new Reputation(o, avis.avis(o.id()))).toList(), criteres);
        model.addAttribute("prenom", prenom);
        model.addAttribute("adresse", adresse);
        model.addAttribute("choisi", choisi);
        model.addAttribute("criteres", criteres);
        model.addAttribute("recommandes", classement);
        model.addAttribute("langues", ProfilOrthophoniste.LANGUES_PARENTS);
        model.addAttribute("besoins", ProfilOrthophoniste.BESOINS_PARENTS);
        model.addAttribute("gouvernorats", ProfilOrthophoniste.GOUVERNORATS);
        model.addAttribute("sansCabinet", Recommandation.sansCabinet(criteres.villes(), proposes));
        return "parents/choix";
    }

    /** La valeur proposée si l'orthophoniste l'a dans son profil, sinon la première qu'il a. */
    private static String parmi(String proposee, List<String> possibles, List<String> profil) {
        return profil.contains(proposee) ? proposee : possibles.stream().filter(profil::contains).findFirst().orElse(proposee);
    }

    /** Langue des dernières séances de l'enfant (Arabe ou Français), ou vide s'il n'a pas encore joué. */
    private String langueDesSeances(String enfantId) {
        return suivi.feedbacks(enfantId).stream().map(f -> f.langue() == null ? "" : f.langue()).findFirst()
            .map(l -> l.startsWith("ar") ? "Arabe" : l.startsWith("fr") ? "Français" : "").orElse("");
    }

    @PostMapping("/parents/inscription/orthophoniste")
    public String inscrire(@RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                           @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                           @RequestParam(name = "langue", required = false) String langue,
                           @RequestParam(name = "ville", required = false) List<String> villes,
                           @RequestParam(name = "besoin", required = false) String besoin,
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
            return choixOrthophoniste(inscription, langue, villes, besoin, model);
        }
    }

    /** Un enfant de la formule gratuite passe à Nutq Plus. choisi : si le parent vient de la page d'un orthophoniste. */
    @GetMapping("/parents/enfants/{id}/orthophoniste")
    public String ajouterOrthophoniste(@PathVariable("id") String enfantId,
                                       @RequestParam(name = "choisi", defaultValue = "") String choisi,
                                       @RequestParam(name = "langue", required = false) String langue,
                                       @RequestParam(name = "ville", required = false) List<String> villes,
                                       @RequestParam(name = "besoin", required = false) String besoin,
                                       @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient enfant = enfantDe(compte, enfantId);
        if (enfant.isSuivi()) {
            return "redirect:/parents?enfant=" + enfant.id();
        }
        model.addAttribute("dejaInscrit", true);
        return pageChoix(enfant.prenom(), "/parents/enfants/" + enfant.id() + "/orthophoniste", choisi,
            langue, villes, besoin, langueDesSeances(enfant.id()), model);
    }

    @PostMapping("/parents/enfants/{id}/orthophoniste")
    public String changerDeFormule(@PathVariable("id") String enfantId,
                                   @RequestParam(name = "orthophoniste", defaultValue = "") String orthophonisteId,
                                   @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                                   @RequestParam(name = "langue", required = false) String langue,
                                   @RequestParam(name = "ville", required = false) List<String> villes,
                                   @RequestParam(name = "besoin", required = false) String besoin,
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
            return ajouterOrthophoniste(enfantId, orthophonisteId, langue, villes, besoin, compte, model);
        }
    }

    /** Toutes formules : seulement des syllabes, des mots ou des phrases, ou selon le niveau de l'enfant (0). */
    @PostMapping("/parents/enfants/{id}/type")
    public String choisirType(@PathVariable("id") String enfantId, @RequestParam("type") int type,
                              @SessionAttribute(AccesEspaces.COMPTE) Compte compte, RedirectAttributes messages) {
        Patient enfant = enfantDe(compte, enfantId);
        Parcours p = parcours.getIfAvailable();
        if (p == null || type < Parcours.SELON_NIVEAU || type > Parcours.NIVEAUX) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        p.choisirType(enfant.id(), type);
        messages.addFlashAttribute("typeChoisi", true);
        return "redirect:/parents?enfant=" + enfant.id() + "#type";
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
        if (p != null) {
            // Moteur IA branché : l'enfant commence ce son au niveau 1, puis monte de niveau en réussissant
            p.choisirSon(enfant.id(), langue, son);
            messages.addFlashAttribute(p.programme(enfant.id(), langue).isPresent() ? "seancePrete" : "parcoursIndisponible", true);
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
        videos.consentement(enfant.id(), accord);
        messages.addFlashAttribute("accordVideoChange", true);
        return "redirect:/parents?enfant=" + enfant.id() + "#video-bouche";
    }

    /** Sons que le parent peut choisir : ceux du moteur IA s'il est branché. */
    private List<String> sons() {
        Parcours p = parcours.getIfAvailable();
        return p == null ? SONS : p.choixDesParents();
    }

    /** L'orthophoniste a déjà créé la fiche : le parent la rejoint avec le code reçu au cabinet. */
    @GetMapping("/parents/code")
    public String formulaireCode() {
        return "parents/code";
    }

    @PostMapping("/parents/code")
    public String verifierInvitation(@RequestParam("code") String code, @RequestParam("naissance") String naissance,
                                     @SessionAttribute(AccesEspaces.COMPTE) Compte compte, HttpSession session, Model model) {
        session.removeAttribute(INVITATION);
        try {
            LocalDate date = LecteurInscription.lireDate(naissance);
            Patient enfant = patients.previsualiserInvitation(compte, code, date);
            session.setAttribute(INVITATION, new Invitation(compte.identifiant(), code, date, enfant.id()));
            model.addAttribute("enfant", enfant);
            return "parents/invitation-plus";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage());
            return formulaireCode();
        }
    }

    @PostMapping("/parents/code/confirmer")
    public String confirmerInvitation(@RequestParam("enfant") String enfantId,
                                      @RequestParam(name = "accord", defaultValue = "false") boolean accord,
                                      @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                      HttpSession session, Model model, RedirectAttributes messages) {
        if (!(session.getAttribute(INVITATION) instanceof Invitation invitation)
                || !invitation.parent().equals(compte.identifiant()) || !invitation.patientId().equals(enfantId)) {
            return "redirect:/parents/code";
        }
        try {
            if (!accord) {
                model.addAttribute("enfant", patients.previsualiserInvitation(compte, invitation.code(), invitation.naissance()));
                model.addAttribute("erreur", "Votre accord est nécessaire pour activer le suivi.");
                return "parents/invitation-plus";
            }
            Patient enfant = patients.rejoindre(compte, invitation.code(), invitation.naissance());
            session.removeAttribute(INVITATION);
            return terminer(enfant, session, messages);
        } catch (IllegalArgumentException e) {
            session.removeAttribute(INVITATION);
            model.addAttribute("erreur", e.getMessage());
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
