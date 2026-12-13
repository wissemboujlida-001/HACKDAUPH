package tn.nutq.web.controller;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.bouche.VideosBouche;
import tn.nutq.web.model.Avancement;
import tn.nutq.web.model.BilanParent;
import tn.nutq.web.model.Compte;
import tn.nutq.web.model.DetailMot;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.InfosParents;
import tn.nutq.web.model.Orthophoniste;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Reputation;
import tn.nutq.web.model.StatistiquesFautes;
import tn.nutq.web.moteur.EssaisAnalyses;
import tn.nutq.web.moteur.EtatMoteur;
import tn.nutq.web.moteur.MoteurClient;
import tn.nutq.web.saisie.LecteurInscription;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.sauvegarde.SeancesEnCours;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.service.AvisService;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.ProgrammeService;
import tn.nutq.web.service.ProgressionService;
import tn.nutq.web.service.PropositionService;
import tn.nutq.web.service.SuiviService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Espace orthophoniste : la liste de ses patients, puis la fiche de chacun.
 * Le rôle est contrôlé par AccesEspaces ; patientDe() refuse le patient d'un autre orthophoniste.
 */
@Controller
@RequestMapping("/orthophoniste")
public class OrthophonisteController {

    private final PatientService patients;
    private final SuiviService suivi;
    private final ProgrammeService programmes;
    private final PropositionService propositions;
    private final ProgressionService progressions;
    private final AvisService avis;
    private final VideosBouche videos;
    private final EssaisAnalyses essais;
    private final SeancesEnCours enCours;
    /** Présent quand le moteur IA est branché : il calcule les statistiques des fautes. */
    private final ObjectProvider<MoteurClient> moteur;
    private final ObjectProvider<EtatMoteur> etatMoteur;

    /** Statut d'une observation de bilan, et le badge vu par les parents. */
    private static final Map<String, String> STATUTS = statuts();

    private static Map<String, String> statuts() {
        Map<String, String> s = new java.util.LinkedHashMap<>();
        s.put("a-travailler", "À travailler");
        s.put("en-progres", "En progrès");
        s.put("acquis", "Acquis");
        return java.util.Collections.unmodifiableMap(s);
    }

    /** Une vidéo de la bouche et le texte de son exercice. terminee : la séance peut être vérifiée. */
    public record VideoExercice(String seanceId, int etape, LocalDateTime date, String langue, String exercice, boolean terminee) {
    }

    public OrthophonisteController(PatientService patients, SuiviService suivi, ProgrammeService programmes,
                                   PropositionService propositions, ProgressionService progressions,
                                   AvisService avis, VideosBouche videos, EssaisAnalyses essais, SeancesEnCours enCours,
                                   ObjectProvider<MoteurClient> moteur, ObjectProvider<EtatMoteur> etatMoteur) {
        this.patients = patients;
        this.suivi = suivi;
        this.programmes = programmes;
        this.propositions = propositions;
        this.progressions = progressions;
        this.avis = avis;
        this.videos = videos;
        this.essais = essais;
        this.enCours = enCours;
        this.moteur = moteur;
        this.etatMoteur = etatMoteur;
    }

    /** Une ligne de la liste. derniere : séance terminée, ou null. enCours : séance commencée, ou null. attendParent : code pas encore utilisé. */
    public record Resume(Patient patient, int nonLus, FeedbackSeance derniere, FeedbackSeance enCours, String prochaineSeance,
                         boolean attendParent) {
    }

    @GetMapping
    public String listePatients(@SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        model.addAttribute("compte", compte);
        model.addAttribute("patients", patients.patientsDe(compte).stream()
            .map(this::resumer)
            .sorted(Comparator.comparing((Resume r) -> r.nonLus() == 0) // les nouveaux feedbacks d'abord,
                .thenComparing(r -> r.enCours() == null))            // puis les séances en cours
            .toList());
        patients.orthophonistesDe(compte).stream().findFirst()
            .ifPresent(o -> model.addAttribute("reputation", new Reputation(o, avis.avis(o.id()))));
        return "orthophoniste/patients";
    }

    private Resume resumer(Patient patient) {
        List<FeedbackSeance> feedbacks = suivi.feedbacks(patient.id());
        return new Resume(patient, suivi.nonLus(patient.id()), feedbacks.isEmpty() ? null : feedbacks.get(0),
            enCours.de(patient.id()).stream().findFirst().orElse(null), suivi.infosParents(patient.id()).prochaineSeance(), patients.codeParent(patient.id()).isPresent());
    }

    /** Ajoute au site un enfant suivi au cabinet. */
    @GetMapping("/ajout")
    public String formulaireAjout(@SessionAttribute(AccesEspaces.COMPTE) Compte compte) {
        // Le parent lira ce profil : il doit exister d'abord
        return patients.orthophonistesDe(compte).isEmpty() ? "redirect:/orthophoniste/profil" : "orthophoniste/ajout";
    }

    @PostMapping("/ajout")
    public String ajouter(@RequestParam("prenom") String prenom,
                          @RequestParam("nom") String nom,
                          @RequestParam("naissance") String naissance,
                          @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Orthophoniste fiche = patients.orthophonistesDe(compte).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        try {
            Patient patient = patients.ajouter(compte, LecteurInscription.lireEnfant(prenom, nom, naissance, fiche.id()));
            return versFiche(patient) + "/invitation";
        } catch (IllegalArgumentException e) {
            model.addAttribute("erreur", e.getMessage()); // la page réaffiche la saisie
            return formulaireAjout(compte);
        }
    }

    /** Feuille à donner au parent, avec son code. Retour à la fiche s'il l'a déjà utilisé. */
    @GetMapping("/patients/{id}/invitation")
    public String invitation(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient patient = patientDe(compte, id);
        Optional<String> code = patients.codeParent(id);
        if (code.isEmpty()) {
            return versFiche(patient);
        }
        model.addAttribute("patient", patient);
        model.addAttribute("code", code.get());
        return "orthophoniste/invitation";
    }

    @PostMapping("/patients/{id}/annulation")
    public String annulerAjout(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte) {
        patients.annulerAjout(compte, patientDe(compte, id).id());
        return "redirect:/orthophoniste";
    }

    @GetMapping("/patients/{id}")
    public String fiche(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient patient = patientDe(compte, id);
        List<FeedbackSeance> feedbacks = suivi.feedbacks(id);
        model.addAttribute("patient", patient);
        model.addAttribute("attendParent", patients.codeParent(id).isPresent());
        model.addAttribute("feedbacks", feedbacks);
        model.addAttribute("enCours", enCours.de(id));
        model.addAttribute("nonLus", suivi.nonLus(id));
        model.addAttribute("avancement", Avancement.de(feedbacks));
        model.addAttribute("progression", progressions.progression(id));
        model.addAttribute("infos", suivi.infosParents(id));
        model.addAttribute("programmes", List.of(programmes.programme(id, "fr"), programmes.programme(id, "ar")));
        ajouterSuiviDesFautes(patient, feedbacks, model);
        return "orthophoniste/fiche";
    }

    /**
     * Bilan du patient, à consulter et à imprimer : progrès, statistiques des fautes, vidéos de la bouche,
     * et les observations que l'orthophoniste écrit pour les parents.
     */
    @GetMapping("/patients/{id}/bilan")
    public String bilan(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient patient = patientDe(compte, id);
        List<FeedbackSeance> feedbacks = suivi.feedbacks(id);
        model.addAttribute("patient", patient);
        model.addAttribute("compte", compte);
        model.addAttribute("aujourdhui", LocalDateTime.now());
        model.addAttribute("feedbacks", feedbacks);
        model.addAttribute("avancement", Avancement.de(feedbacks));
        model.addAttribute("progression", progressions.progression(id));
        model.addAttribute("infos", suivi.infosParents(id));
        model.addAttribute("observations", suivi.bilansParents(id));
        model.addAttribute("statuts", STATUTS);
        ajouterSuiviDesFautes(patient, feedbacks, model);
        return "orthophoniste/bilan";
    }

    /** Observation de bilan écrite par l'orthophoniste : elle apparaît dans l'espace parents. */
    @PostMapping("/patients/{id}/bilan/observations")
    public String ajouterObservation(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                     @RequestParam("son") String son, @RequestParam("statut") String statut,
                                     @RequestParam("explication") String explication,
                                     @RequestParam(name = "conseil", defaultValue = "") String conseil,
                                     RedirectAttributes messages) {
        Patient patient = patientDe(compte, id);
        if (son.isBlank() || explication.isBlank() || !STATUTS.containsKey(statut)
                || son.length() > 80 || explication.length() > 1000 || conseil.length() > 1000) {
            messages.addFlashAttribute("observationErreur", "Indiquez le son ou le thème (80 caractères au plus), le statut et votre observation (1000 caractères au plus).");
            messages.addFlashAttribute("saisieSon", son);
            messages.addFlashAttribute("saisieExplication", explication);
            messages.addFlashAttribute("saisieConseil", conseil);
        } else {
            suivi.ajouterBilanParent(patient.id(), new BilanParent(son.strip(), STATUTS.get(statut), statut,
                explication.strip(), conseil.strip()));
            messages.addFlashAttribute("observationAjoutee", true);
        }
        return "redirect:/orthophoniste/patients/" + patient.id() + "/bilan#observations";
    }

    @PostMapping("/patients/{id}/bilan/observations/{index}/retrait")
    public String retirerObservation(@PathVariable("id") String id, @PathVariable("index") int index,
                                     @SessionAttribute(AccesEspaces.COMPTE) Compte compte) {
        Patient patient = patientDe(compte, id);
        suivi.retirerBilanParent(patient.id(), index);
        return "redirect:/orthophoniste/patients/" + patient.id() + "/bilan#observations";
    }

    /** Statistiques des fautes (moteur IA) et vidéos de la bouche, pour la fiche et le bilan. */
    private void ajouterSuiviDesFautes(Patient patient, List<FeedbackSeance> feedbacks, Model model) {
        MoteurClient m = moteur.getIfAvailable();
        List<MoteurClient.EssaiPourBilan> analyses = essais.pourLeBilan(patient.id());
        StatistiquesFautes stats = null;
        EtatMoteur etat = etatMoteur.getIfAvailable();
        if (m != null && !analyses.isEmpty()) {
            if (etat != null && !etat.disponible()) {
                model.addAttribute("statsIndisponibles", true); // sans attendre un moteur qui ne répond pas
            } else {
                try {
                    stats = m.bilan(analyses);
                } catch (MoteurClient.Indisponible e) {
                    if (etat != null) {
                        etat.signalerPanne();
                    }
                    model.addAttribute("statsIndisponibles", true);
                }
            }
        }
        model.addAttribute("moteurActif", m != null);
        model.addAttribute("stats", stats);
        model.addAttribute("videosBouche", videosDe(patient, feedbacks));
    }

    /** Toutes les vidéos gardées, la plus récente d'abord, même si l'enfant a abandonné la séance. */
    private List<VideoExercice> videosDe(Patient patient, List<FeedbackSeance> feedbacks) {
        List<VideoExercice> liste = new ArrayList<>();
        for (String seanceId : videos.seances(patient.id())) {
            Optional<FeedbackSeance> terminee = feedbacks.stream().filter(f -> f.id().equals(seanceId)).findFirst();
            FeedbackSeance seance = terminee.or(() -> enCours.de(patient.id()).stream()
                .filter(f -> f.id().equals(seanceId)).findFirst()).orElse(null);
            for (int etape : videos.etapes(patient.id(), seanceId)) {
                // Séance abandonnée : le texte de l'exercice vient du dernier essai analysé par le moteur
                EssaisAnalyses.Essai essai = essais.essais(patient.id()).stream()
                    .filter(e -> e.seanceId().equals(seanceId) && e.etape() == etape).reduce((a, b) -> b).orElse(null);
                String texte = seance != null && etape <= seance.lignes().size() ? seance.lignes().get(etape - 1).exercice()
                    : essai != null ? essai.details().stream().map(DetailMot::mot).collect(Collectors.joining(" "))
                    : "Exercice " + etape;
                String langue = seance != null ? seance.langue() : essai != null ? essai.langue() : "fr";
                liste.add(new VideoExercice(seanceId, etape, videos.date(patient.id(), seanceId, etape), langue, texte,
                    terminee.isPresent()));
            }
        }
        liste.sort(Comparator.comparing(VideoExercice::date).reversed());
        return liste;
    }

    @PostMapping("/patients/{id}/suivi")
    public String modifierSuivi(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                @RequestParam("prochaineSeance") String prochaineSeance,
                                @RequestParam("messageParents") String messageParents,
                                RedirectAttributes messages) {
        Patient patient = patientDe(compte, id);
        suivi.modifierInfosParents(patient.id(), new InfosParents(prochaineSeance, messageParents));
        messages.addFlashAttribute("enregistre", true);
        return versFiche(patient) + "#parents";
    }

    @PostMapping("/patients/{id}/programme")
    public String modifierProgramme(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                    @RequestParam("langue") String langue,
                                    @RequestParam("son") String son,
                                    @RequestParam("exercices") String exercices,
                                    RedirectAttributes messages) {
        Patient patient = patientDe(compte, id);
        messages.addFlashAttribute("programmeLangue", langue);
        try {
            programmes.enregistrer(patient.id(), LecteurProgramme.lire(langue, son, exercices));
        } catch (IllegalArgumentException e) {
            // On rend la saisie telle quelle pour qu'elle puisse être corrigée
            messages.addFlashAttribute("programmeErreur", e.getMessage());
            messages.addFlashAttribute("saisieSon", son);
            messages.addFlashAttribute("saisieExercices", exercices);
        }
        return versFiche(patient) + "#mots-" + ("ar".equals(langue) ? "ar" : "fr");
    }

    @PostMapping("/patients/{id}/feedbacks-lus")
    public String marquerLus(@PathVariable("id") String id, @SessionAttribute(AccesEspaces.COMPTE) Compte compte) {
        Patient patient = patientDe(compte, id);
        suivi.marquerLus(patient.id());
        return versFiche(patient);
    }

    /** L'orthophoniste confirme ou corrige l'avis de l'IA, mot par mot. */
    @GetMapping("/patients/{id}/seances/{seance}")
    public String pageVerification(@PathVariable("id") String id, @PathVariable("seance") String seanceId,
                                   @SessionAttribute(AccesEspaces.COMPTE) Compte compte, Model model) {
        Patient patient = patientDe(compte, id);
        FeedbackSeance seance = seanceDe(patient, seanceId);
        model.addAttribute("patient", patient);
        model.addAttribute("seance", seance);
        model.addAttribute("videos", videos.etapes(patient.id(), seance.id()));
        return "orthophoniste/verification";
    }

    /** Vidéo de la bouche pendant un exercice (Nutq Plus, avec l'accord du parent). etape : à partir de 1. */
    @GetMapping("/patients/{id}/seances/{seance}/videos/{etape}")
    public ResponseEntity<Resource> videoBouche(@PathVariable("id") String id, @PathVariable("seance") String seanceId,
                                                @PathVariable("etape") int etape,
                                                @SessionAttribute(AccesEspaces.COMPTE) Compte compte) {
        Patient patient = patientDe(compte, id);
        if (!videos.seances(patient.id()).contains(seanceId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return videos.video(patient.id(), seanceId, etape)
            .map(f -> ResponseEntity.ok().contentType(MediaType.parseMediaType("video/webm"))
                .<Resource>body(new FileSystemResource(f)))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    /** choix : « mot-{ligne}-{mot} » vaut « reussi » ou « a-revoir ». Un mot sans réponse garde son résultat. */
    @PostMapping("/patients/{id}/seances/{seance}")
    public String verifierSeance(@PathVariable("id") String id, @PathVariable("seance") String seanceId,
                                 @SessionAttribute(AccesEspaces.COMPTE) Compte compte,
                                 @RequestParam Map<String, String> choix, RedirectAttributes messages) {
        Patient patient = patientDe(compte, id);
        FeedbackSeance seance = seanceDe(patient, seanceId);
        List<Set<String>> aRevoir = new ArrayList<>();
        for (int l = 0; l < seance.lignes().size(); l++) {
            FeedbackSeance.Ligne ligne = seance.lignes().get(l);
            Set<String> motsDeLaLigne = new HashSet<>();
            for (int m = 0; m < ligne.motsAVerifier().size(); m++) {
                String mot = ligne.motsAVerifier().get(m);
                String reponse = choix.get("mot-" + l + "-" + m);
                if (reponse == null ? ligne.motsARevoir().contains(mot) : "a-revoir".equals(reponse)) {
                    motsDeLaLigne.add(mot);
                }
            }
            aRevoir.add(motsDeLaLigne);
        }
        suivi.enregistrerVerification(patient.id(), seance.verifier(aRevoir));

        // Une séance vérifiée a forcément été lue
        if (suivi.feedbacks(id).stream().limit(suivi.nonLus(id)).allMatch(FeedbackSeance::verifiee)) {
            suivi.marquerLus(id);
        }
        messages.addFlashAttribute("seanceVerifiee", seanceId);
        return versFiche(patient) + "#feedback";
    }

    /** Propositions de l'IA, appelées par orthophoniste.js. Rien n'est donné à l'enfant à cette étape. */
    @PostMapping("/propositions")
    @ResponseBody
    public List<String> proposer(@RequestParam("langue") String langue,
                                 @RequestParam("son") String son,
                                 @RequestParam("type") String type) {
        return propositions.proposer(langue, son, type);
    }

    private Patient patientDe(Compte compte, String id) {
        return patients.trouver(compte, id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private FeedbackSeance seanceDe(Patient patient, String seanceId) {
        return suivi.feedbacks(patient.id()).stream()
            .filter(f -> f.id().equals(seanceId) && f.isVerifiable())
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String versFiche(Patient patient) {
        return "redirect:/orthophoniste/patients/" + patient.id();
    }
}
