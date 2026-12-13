package tn.nutq.web.moteur;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tn.nutq.web.model.Mot;
import tn.nutq.web.model.Programme;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Les mots choisis par l'orthophoniste, découpés pour l'enfant : chaque mot de plusieurs syllabes est précédé
 * de la syllabe qui contient le son travaillé (« cha », puis « chapeau »). L'enfant va droit à la difficulté.
 * Le jeu fait la même chose (le moteur le fait déjà dans ses niveaux). L'orthophoniste voit toujours ses mots.
 * Sans moteur, le programme reste tel quel.
 */
@Component
@ConditionalOnProperty(name = "nutq.moteur.actif", havingValue = "true")
public class Decoupage {

    private static final Logger JOURNAL = LoggerFactory.getLogger(Decoupage.class);

    private final MoteurClient moteur;
    private final EtatMoteur etat;
    /** Le même programme donne toujours le même découpage : la séance en cours n'est pas recommencée. */
    private final Map<Programme, Programme> deja = new HashMap<>();

    public Decoupage(MoteurClient moteur, EtatMoteur etat) {
        this.moteur = moteur;
        this.etat = etat;
    }

    /** Le programme choisi par l'orthophoniste, avec la syllabe difficile avant chaque mot seul. */
    public synchronized Programme pourLEnfant(Programme choisi) {
        Programme connu = deja.get(choisi);
        if (connu != null) {
            return connu;
        }
        List<String> seuls = choisi.exercices().stream().filter(e -> e.size() == 1).map(e -> e.get(0).complet()).toList();
        if (seuls.isEmpty() || !etat.disponible()) {
            return choisi;
        }
        Map<String, String> difficile = new HashMap<>();
        try {
            for (MoteurClient.SyllabesDuMot s : moteur.syllabes(choisi.langue(), choisi.son(), seuls)) {
                if (!s.aTravailler().isEmpty()) {
                    difficile.put(s.mot(), s.aTravailler().get(0));
                }
            }
        } catch (MoteurClient.Indisponible e) {
            etat.signalerPanne();
            JOURNAL.warn("Découpage en syllabes indisponible : {}", e.getMessage());
            return choisi; // pas gardé : on réessaiera quand le moteur répondra
        } catch (MoteurClient.SonInconnu e) {
            deja.put(choisi, choisi); // son que le moteur ne connaît pas : les mots restent entiers
            return choisi;
        }
        List<String> lignes = choisi.texte().lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
        if (lignes.size() != choisi.total()) {
            return choisi; // texte et exercices ne correspondent pas : on ne touche à rien
        }
        List<String> texte = new ArrayList<>();
        List<List<Mot>> exercices = new ArrayList<>();
        for (int i = 0; i < choisi.total(); i++) {
            List<Mot> exercice = choisi.exercices().get(i);
            String syllabe = exercice.size() == 1 ? difficile.get(exercice.get(0).complet()) : null;
            if (syllabe != null) {
                texte.add(syllabe);
                exercices.add(List.of(new Mot(syllabe, List.of(syllabe), "")));
            }
            texte.add(lignes.get(i));
            exercices.add(exercice);
        }
        Programme decoupe = new Programme(choisi.langue(), choisi.son(), String.join("\n", texte), List.copyOf(exercices));
        deja.put(choisi, decoupe);
        return decoupe;
    }
}
