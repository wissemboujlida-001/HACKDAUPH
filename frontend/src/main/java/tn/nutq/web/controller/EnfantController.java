package tn.nutq.web.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.SessionAttribute;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import tn.nutq.web.bouche.AccordsVideo;
import tn.nutq.web.bouche.VideosBouche;
import tn.nutq.web.jeu.Badge;
import tn.nutq.web.jeu.Carte;
import tn.nutq.web.jeu.Coffre;
import tn.nutq.web.jeu.Progression;
import tn.nutq.web.jeu.Recompense;
import tn.nutq.web.jeu.ReponseLecture;
import tn.nutq.web.model.Aides;
import tn.nutq.web.model.FeedbackSeance;
import tn.nutq.web.model.Mot;
import tn.nutq.web.model.Patient;
import tn.nutq.web.model.Programme;
import tn.nutq.web.model.ResultatAnalyse;
import tn.nutq.web.model.Seance;
import tn.nutq.web.moteur.Decoupage;
import tn.nutq.web.moteur.EssaisAnalyses;
import tn.nutq.web.moteur.EtatMoteur;
import tn.nutq.web.moteur.Parcours;
import tn.nutq.web.moteur.VoixModele;
import tn.nutq.web.sauvegarde.SeancesEnCours;
import tn.nutq.web.securite.AccesEspaces;
import tn.nutq.web.securite.AppareilEnfant;
import tn.nutq.web.service.AnalyseVocaleService;
import tn.nutq.web.service.PatientService;
import tn.nutq.web.service.ProgrammeService;
import tn.nutq.web.service.ProgressionService;
import tn.nutq.web.service.SuiviService;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Optional;

/** Espace enfant : entrée par l'identifiant, carte, exercices, bilan. L'accès est contrôlé par AccesEspaces. */
@Controller
public class EnfantController {

    // Attributs de session, propres à chaque enfant : voir cle(). Il y a une séance par langue.
    private static final String SEANCE = "seance-";
    private static final String LANGUE = "langue";
    private static final String AIDES = "aides";
    /** Changement de niveau du parcours à la fin de la séance, montré dans le bilan. */
    private static final String PASSAGE = "passage-";
    /** Volume de la voix (dB) des mots réussis de l'enfant, pendant sa visite : sa voix habituelle (comme app.py). */
    private static final String NIVEAUX_VOIX = "niveaux-voix";

    private static final String CARTE = "redirect:/enfant";
    /** En dessous, la page demande seulement de relire (même seuil dans exercice.js). */
    private static final double CONFIANCE_MINIMALE = 0.70;

    private final ProgrammeService programmes;
    private final AnalyseVocaleService analyse;
    private final SuiviService suivi;
    private final ProgressionService progressions;
    private final PatientService patients;
    private final AppareilEnfant appareil;
    private final AccordsVideo accords;
    private final VideosBouche videos;
    private final EssaisAnalyses essais;
    private final SeancesEnCours enCours;
    /** Présent quand le moteur IA est branché (nutq.moteur.actif=true). */
    private final ObjectProvider<Parcours> parcours;
    private final ObjectProvider<EtatMoteur> etatMoteur;
    private final ObjectProvider<VoixModele> voixModele;
    private final ObjectProvider<Decoupage> decoupage;

    public EnfantController(ProgrammeService programmes, AnalyseVocaleService analyse, SuiviService suivi,
                            ProgressionService progressions, PatientService patients,
                            AppareilEnfant appareil, AccordsVideo accords, VideosBouche videos,
                            EssaisAnalyses essais, SeancesEnCours enCours, ObjectProvider<Parcours> parcours,
                            ObjectProvider<EtatMoteur> etatMoteur, ObjectProvider<VoixModele> voixModele,
                            ObjectProvider<Decoupage> decoupage) {
        this.programmes = programmes;
        this.analyse = analyse;
        this.suivi = suivi;
        this.progressions = progressions;
        this.patients = patients;
        this.appareil = appareil;
        this.accords = accords;
        this.videos = videos;
        this.essais = essais;
        this.enCours = enCours;
        this.parcours = parcours;
        this.etatMoteur = etatMoteur;
        this.voixModele = voixModele;
        this.decoupage = decoupage;
    }

    @ModelAttribute("enfantNom")
    public String enfantNom(@SessionAttribute(name = AccesEspaces.JOUEUR, required = false) Patient joueur) {
        return joueur == null ? null : joueur.prenom();
    }

    // 1. Entrée de l'espace enfant, avec l'identifiant donné à l'inscription
    @GetMapping("/enfant/entree")
    public String entree() {
        return "enfant/entree";
    }

    @PostMapping("/enfant/entree")
    public String entrer(@RequestParam("identifiant") String identifiant, HttpServletRequest requete,
                         HttpServletResponse reponse, RedirectAttributes messages) {
        Optional<Patient> patient = patients.parIdentifiant(identifiant.strip());
        if (patient.isEmpty()) {
            messages.addFlashAttribute("erreur", true);
            messages.addFlashAttribute("identifiant", identifiant);
            return "redirect:/enfant/entree";
        }
        appareil.commencer(patient.get(), requete, reponse);
        return CARTE;
    }

    /** Changer de joueur : l'appareil oublie l'enfant. Une séance commencée est gardée tant que la session dure. */
    @PostMapping("/enfant/sortie")
    public String sortir(HttpServletRequest requete, HttpServletResponse reponse) {
        appareil.oublier(requete, reponse);
        return "redirect:/enfant/entree";
    }

    // 2. La carte de la séance
    @GetMapping("/enfant")
    public String espaceEnfant(@RequestParam(name = "langue", required = false) String langue,
                               HttpSession session, Model model) {
        if (langue != null) {
            session.setAttribute(cle(session, LANGUE), "ar".equals(langue) ? "ar" : "fr");
        }
        Seance seance = seanceCourante(session);
        model.addAttribute("seance", seance);
        model.addAttribute("carte", Carte.de(seance));
        model.addAttribute("aides", aides(session));
        model.addAttribute("progression", progressions.progression(joueur(session).id()));
        model.addAttribute("badges", Badge.values());
        Parcours p = parcours.getIfAvailable();
        if (p != null && p.suit(joueur(session).id(), seance.getLangue())
                && p.etat(joueur(session).id(), seance.getLangue()).son().equals(seance.getProgramme().son())) {
            model.addAttribute("niveauParcours", p.etat(joueur(session).id(), seance.getLangue()));
            model.addAttribute("typeExercices", nomDuType(p.type(joueur(session).id())));
            model.addAttribute("niveauProchain", seance.isTerminee()); // la séance finie montre déjà le niveau suivant
        }
        return "enfant/carte";
    }

    @PostMapping("/enfant/nouvelle")
    public String nouvelleSeance(@RequestParam("langue") String langue, HttpSession session) {
        Programme programme = programmes.programme(joueur(session).id(), langue);
        session.setAttribute(cle(session, LANGUE), programme.langue());
        session.setAttribute(cle(session, SEANCE + programme.langue()), ouvrir(programme));
        return CARTE;
    }

    @PostMapping("/enfant/aides")
    public String modifierAides(@RequestParam(name = "syllabes", defaultValue = "false") boolean syllabes,
                                @RequestParam(name = "espacement", defaultValue = "false") boolean espacement,
                                @RequestParam(name = "phraseEnAvant", defaultValue = "false") boolean phraseEnAvant,
                                HttpSession session) {
        session.setAttribute(cle(session, AIDES), new Aides(syllabes, espacement, phraseEnAvant));
        return CARTE;
    }

    // 3. Exercice
    @GetMapping("/exercice")
    public String exercice(@RequestParam(name = "etape", defaultValue = "1") int etapeDemandee,
                           HttpSession session, Model model) {
        Seance seance = seanceCourante(session);
        if (seance.isTerminee()) {
            return CARTE;
        }
        int etape = seance.getProgramme().borner(etapeDemandee);
        model.addAttribute("seance", seance);
        model.addAttribute("aides", aides(session));
        model.addAttribute("etape", etape);
        model.addAttribute("totalEtapes", seance.getProgramme().total());
        model.addAttribute("derniere", seance.estDerniere(etape));
        model.addAttribute("mots", seance.getProgramme().exercice(etape));
        model.addAttribute("filmer", filmer(joueur(session)));
        EtatMoteur etat = etatMoteur.getIfAvailable();
        model.addAttribute("moteurEnPanne", etat != null && !etat.disponible());
        return "enfant/exercice";
    }

    /**
     * Bouton « Écouter » : le mot ou la phrase lu par la voix modèle du moteur IA (MP3).
     * Seulement les textes de la séance en cours, dans sa langue : ce n'est pas une voix pour n'importe quel texte.
     * 404 ou 503 : la page prend la voix de l'appareil.
     */
    @GetMapping("/exercice/voix")
    public ResponseEntity<byte[]> voixModele(@RequestParam(name = "texte", defaultValue = "") String texte,
                                             @RequestParam(name = "seance", required = false) String idSeance,
                                             HttpSession session) {
        VoixModele voix = voixModele.getIfAvailable();
        Seance seance = seanceCourante(session);
        if (!correspondALaPage(seance, idSeance)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
        String demande = texte.strip();
        if (voix == null || !textesAEcouter(seance.getProgramme()).contains(demande)) {
            return ResponseEntity.notFound().build();
        }
        return voix.mp3(demande, seance.getLangue())
            .map(mp3 -> ResponseEntity.ok().contentType(MediaType.valueOf("audio/mpeg"))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate()).body(mp3))
            .orElseGet(() -> ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build());
    }

    /** Ce que exercice.js peut faire lire : chaque mot, et chaque exercice entier (ses mots séparés par une espace). */
    static Set<String> textesAEcouter(Programme programme) {
        Set<String> textes = new HashSet<>();
        for (int etape = 1; etape <= programme.total(); etape++) {
            List<String> mots = programme.exercice(etape).stream().map(Mot::complet).toList();
            textes.addAll(mots);
            textes.add(String.join(" ", mots));
        }
        return textes;
    }

    /** Bouton « Continuer » : retour à la carte, ou fin de séance si tout est fait. Un exercice non lu est passé. */
    @PostMapping("/exercice/suite")
    public String continuer(@RequestParam("etape") int etapeDemandee,
                            @RequestParam(name = "seance", required = false) String idSeance, HttpSession session) {
        Seance seance = seanceCourante(session);
        if (!correspondALaPage(seance, idSeance)) {
            return CARTE;
        }
        seance.passer(seance.getProgramme().borner(etapeDemandee));
        return seance.isToutFait() ? terminerSeance(session) : CARTE + "?avance";
    }

    // 4. Fin de séance : le feedback part une seule fois à l'orthophoniste, puis l'enfant voit son bilan
    @PostMapping("/bilan")
    public String terminerSeance(HttpSession session) {
        Seance seance = seanceCourante(session);
        if (seance.terminer()) {
            String patientId = joueur(session).id();
            FeedbackSeance feedback = seance.feedback();
            suivi.envoyerFeedback(patientId, feedback);
            enCours.retirer(patientId, seance.getLangue());
            seance.setRecompense(recompenser(seance, patientId));
            Parcours p = parcours.getIfAvailable();
            if (p != null) {
                p.terminer(patientId, seance.getProgramme(), feedback)
                    .ifPresent(passage -> session.setAttribute(cle(session, PASSAGE + seance.getId()), passage));
            }
        }
        return "redirect:/bilan";
    }

    @GetMapping("/bilan")
    public String bilanSeance(HttpSession session, Model model) {
        Seance seance = seanceCourante(session);
        if (!seance.isTerminee()) {
            return CARTE;
        }
        model.addAttribute("recompense", seance.getRecompense());
        model.addAttribute("progression", progressions.progression(joueur(session).id()));
        model.addAttribute("langue", seance.getLangue());
        model.addAttribute("motsReussis", seance.getMotsReussis());
        model.addAttribute("sonTravaille", seance.getProgramme().son());
        model.addAttribute("passage", session.getAttribute(cle(session, PASSAGE + seance.getId())));
        return "enfant/bilan";
    }

    // 5. Analyse audio appelée par exercice.js. video : la bouche filmée (Nutq Plus, avec l'accord du parent)
    @PostMapping("/api/analyser-audio")
    @ResponseBody
    public ReponseLecture analyserAudio(
            @RequestParam("audio") MultipartFile audio,
            @RequestParam(name = "etape", defaultValue = "1") int etapeDemandee,
            @RequestParam(name = "seance", required = false) String idSeance,
            @RequestParam(name = "video", required = false) MultipartFile video,
            HttpSession session) {

        Seance seance = seanceCourante(session);
        if (!correspondALaPage(seance, idSeance)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "La séance a changé");
        }
        int etape = seance.getProgramme().borner(etapeDemandee);
        List<Mot> mots = seance.getProgramme().exercice(etape);
        Patient joueur = joueur(session);

        boolean plus = plus(joueur);
        ResultatAnalyse resultat = analyse.analyser(audio, seance.getLangue(), seance.getProgramme().son(), etape,
            seance.nouvelEssai(etape), mots, plus, niveauHabituel(session));
        if (!plus) {
            // Formule gratuite : juste ou faux, et l'endroit de l'erreur souligné ; le détail des fautes et la vidéo sont dans Nutq Plus
            resultat = resultat.vraiOuFaux(seance.getLangue());
        }
        List<String> reussis = new ArrayList<>();
        List<String> aRevoir = new ArrayList<>();
        for (int i = 0; i < mots.size(); i++) {
            String statut = resultat.motsStatuts().get(i);
            if ("ok".equals(statut)) {
                reussis.add(mots.get(i).complet());
            } else if (!"doute".equals(statut)) {
                aRevoir.add(mots.get(i).complet());
            }
        }
        // Comme la première version : un mot seul réussi apprend la voix habituelle de l'enfant
        if (mots.size() == 1 && reussis.size() == 1 && resultat.niveauVoix() != null) {
            retenirNiveau(session, resultat.niveauVoix());
        }
        // Dans le doute, on ne compte rien : l'enfant relit (en démonstration : une confiance trop basse)
        if (resultat.juge(CONFIANCE_MINIMALE)) {
            seance.enregistrer(etape, reussis, aRevoir);
            // Détail lettre par lettre, pour les statistiques de l'orthophoniste (vide en démonstration)
            essais.ajouter(joueur.id(), new EssaisAnalyses.Essai(seance.getId(), seance.getDebut(), seance.getLangue(), etape,
                resultat.details()));
            // Comme l'avis de l'IA, la vidéo gardée est celle du dernier essai analysé
            if (video != null && !video.isEmpty() && filmer(joueur)) {
                try {
                    videos.enregistrer(joueur.id(), seance.getId(), etape, video.getBytes());
                } catch (IOException e) {
                    // la vidéo est un plus pour l'orthophoniste : l'exercice continue sans elle
                }
            }
        }
        // L'orthophoniste voit l'exercice tout de suite, sans attendre la fin de la séance
        if (!seance.isTerminee()) {
            enCours.noter(joueur.id(), seance.feedback());
        }
        return new ReponseLecture(resultat, seance.etoiles(etape), seance.getTotalEtoiles());
    }

    private static boolean correspondALaPage(Seance seance, String idSeance) {
        return !seance.isTerminee() && (idSeance == null || seance.getId().equals(idSeance));
    }

    /** Médiane des volumes retenus pendant la visite, null au début (app.py, niveau_habituel). */
    @SuppressWarnings("unchecked")
    private static Double niveauHabituel(HttpSession session) {
        if (!(session.getAttribute(cle(session, NIVEAUX_VOIX)) instanceof List<?> liste) || liste.isEmpty()) {
            return null;
        }
        List<Double> tries = new ArrayList<>((List<Double>) liste);
        tries.sort(null);
        return tries.get(tries.size() / 2);
    }

    @SuppressWarnings("unchecked")
    private static void retenirNiveau(HttpSession session, double niveau) {
        List<Double> liste = session.getAttribute(cle(session, NIVEAUX_VOIX)) instanceof List<?> l
            ? (List<Double>) l : new ArrayList<>();
        liste.add(niveau);
        if (liste.size() > 50) {
            liste.remove(0); // les plus récents comptent
        }
        session.setAttribute(cle(session, NIVEAUX_VOIX), liste);
    }

    /** La bouche n'est filmée qu'avec Nutq Plus et l'accord écrit du parent. */
    private boolean filmer(Patient joueur) {
        return plus(joueur) && accords.donne(joueur.id());
    }

    /** Nutq Plus, d'après la fiche actuelle : le parent a pu changer de formule pendant que l'enfant jouait. */
    private boolean plus(Patient joueur) {
        return patients.parIdentifiant(joueur.identifiant()).map(Patient::isSuivi).orElse(false);
    }

    private Recompense recompenser(Seance seance, String patientId) {
        Progression avant = progressions.progression(patientId);
        List<Badge> nouveaux = seance.badgesMerites().stream().filter(b -> !avant.possede(b)).toList();
        int etoiles = seance.getTotalEtoiles();
        int maximum = seance.getMaximumEtoiles();
        progressions.ajouter(patientId, etoiles, Coffre.coupes(etoiles, maximum), nouveaux);
        boolean niveauGagne = progressions.progression(patientId).getNiveau() != avant.getNiveau();
        return new Recompense(etoiles, maximum, nouveaux, niveauGagne);
    }

    /** Séance de la langue active. Tant qu'elle n'est pas commencée, elle suit les mots choisis par l'orthophoniste. */
    private Seance seanceCourante(HttpSession session) {
        String langue = session.getAttribute(cle(session, LANGUE)) instanceof String l ? l : "fr";
        Seance seance = (Seance) session.getAttribute(cle(session, SEANCE + langue));
        if (seance != null && (seance.isCommencee() || seance.isTerminee())) {
            return seance;
        }
        String patientId = joueur(session).id();
        Programme programme = programmes.programme(patientId, langue);
        // Une prescription peut inclure une syllabe préparatoire pour un mot choisi.
        Parcours p = parcours.getIfAvailable();
        Decoupage d = decoupage.getIfAvailable();
        if (p != null && d != null && !p.suit(patientId, langue)) {
            programme = d.pourLEnfant(programme);
        }
        if (seance == null || !seance.getProgramme().equals(programme)) {
            seance = ouvrir(programme);
            session.setAttribute(cle(session, SEANCE + langue), seance);
        }
        return seance;
    }

    private static Seance ouvrir(Programme programme) {
        if (programme.total() == 0) {
            throw new ParcoursIndisponible();
        }
        return new Seance(programme);
    }

    private static class ParcoursIndisponible extends RuntimeException { }

    @ExceptionHandler(ParcoursIndisponible.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public String parcoursIndisponible() {
        return "enfant/parcours-indisponible";
    }

    /** « les mots » quand le parent a demandé un seul type d'exercices, sinon null. */
    private static String nomDuType(int type) {
        return type == Parcours.SELON_NIVEAU ? null : Parcours.nomNiveau(type);
    }

    private static Aides aides(HttpSession session) {
        return session.getAttribute(cle(session, AIDES)) instanceof Aides aides ? aides : Aides.PAR_DEFAUT;
    }

    private static Patient joueur(HttpSession session) {
        return (Patient) session.getAttribute(AccesEspaces.JOUEUR);
    }

    /** Deux enfants peuvent jouer à tour de rôle sur le même appareil sans mélanger leurs séances. */
    private static String cle(HttpSession session, String nom) {
        return AccesEspaces.cleDuJeu(joueur(session), nom);
    }
}
