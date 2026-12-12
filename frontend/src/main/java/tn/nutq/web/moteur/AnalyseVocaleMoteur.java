package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import tn.nutq.web.model.Mot;
import tn.nutq.web.model.ResultatAnalyse;
import tn.nutq.web.model.Retour;
import tn.nutq.web.service.AnalyseVocaleService;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * La vraie analyse de la voix, par le moteur IA Python. Remplace la démonstration quand nutq.moteur.actif=true.
 * Si le moteur ne répond pas, l'appel échoue (503) : la page propose de réessayer, aucun faux résultat n'est donné.
 */
@Service
@Primary
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class AnalyseVocaleMoteur implements AnalyseVocaleService {

    private static final Logger JOURNAL = LoggerFactory.getLogger(AnalyseVocaleMoteur.class);

    private final MoteurClient moteur;
    private final EtatMoteur etat;

    public AnalyseVocaleMoteur(MoteurClient moteur, EtatMoteur etat) {
        this.moteur = moteur;
        this.etat = etat;
    }

    @Override
    public ResultatAnalyse analyser(MultipartFile audio, String langue, int etape, int essai, List<Mot> mots) {
        return analyser(audio, langue, etape, essai, mots, false);
    }

    @Override
    public ResultatAnalyse analyser(MultipartFile audio, String langue, int etape, int essai, List<Mot> mots, boolean plus) {
        return analyser(audio, langue, "", etape, essai, mots, plus, null);
    }

    @Override
    public ResultatAnalyse analyser(MultipartFile audio, String langue, String son, int etape, int essai, List<Mot> mots,
                                    boolean plus, Double niveauHabituel) {
        List<String> attendus = mots.stream().map(Mot::complet).toList();
        Optional<MoteurClient.Analyse> reponse;
        try {
            reponse = moteur.analyser(audio.getBytes(), nomFichier(audio), langue, attendus, etape, essai, plus, son, niveauHabituel);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "audio illisible", e);
        } catch (MoteurClient.Indisponible e) {
            etat.signalerPanne(); // la page d'exercice suivante le dit à l'enfant
            JOURNAL.warn("Moteur IA indisponible : {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "moteur IA indisponible", e);
        }
        etat.signalerReponse();
        if (reponse.isEmpty()) {
            // Aucune voix entendue (réponse 422) : le message de la première version, et rien n'est compté.
            String titre = "ar".equals(langue) ? "لَمْ أَسْمَعْ صَوْتَكَ. اِقْتَرِبْ مِنَ الْمِيكْرُوفُونِ، اِضْغَطْ وَتَكَلَّمْ."
                : "Je n'ai pas entendu ta voix. Approche-toi du micro, appuie et parle.";
            return new ResultatAnalyse(0, Collections.nCopies(mots.size(), "doute"), titre, "", false,
                List.of(), null, List.of(), Retour.message("rien", titre), null);
        }
        MoteurClient.Analyse a = reponse.get();
        ResultatAnalyse resultat = new ResultatAnalyse(a.confiance(), unStatutParMot(a.motsStatuts(), mots.size()),
            a.feedbackMessage(), a.astuceTactile(), a.erreurDetectee(),
            a.messagesFautes() == null ? List.of() : a.messagesFautes(), a.videoConseil(),
            a.details() == null ? List.of() : a.details(), a.retour(), a.niveauVoix());
        return plus ? resultat : resultat.sansVideo();
    }

    /** Le jeu compte exactement un statut par mot attendu : "ok", "erreur" ou "doute". */
    private static List<String> unStatutParMot(List<String> statuts, int nombre) {
        List<String> sortie = new ArrayList<>();
        for (String s : statuts == null ? List.<String>of() : statuts) {
            sortie.add("ok".equals(s) || "doute".equals(s) ? s : "erreur");
        }
        while (sortie.size() < nombre) {
            sortie.add("erreur");
        }
        return List.copyOf(sortie.subList(0, nombre));
    }

    /** Le moteur lit le format d'après l'extension : webm, mp4, ogg ou wav. */
    private static String nomFichier(MultipartFile audio) {
        String nom = audio.getOriginalFilename();
        if (nom != null && nom.matches("[\\w.-]{1,60}\\.(webm|mp4|ogg|wav)")) {
            return nom;
        }
        String type = String.valueOf(audio.getContentType());
        return "lecture." + (type.contains("wav") ? "wav" : type.contains("mp4") ? "mp4" : type.contains("ogg") ? "ogg" : "webm");
    }
}
