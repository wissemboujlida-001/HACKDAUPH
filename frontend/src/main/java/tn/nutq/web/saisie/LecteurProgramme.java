package tn.nutq.web.saisie;

import tn.nutq.web.model.Mot;
import tn.nutq.web.model.Programme;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Transforme la saisie de l'orthophoniste en exercices prêts à afficher.
 * Un exercice par ligne, « / » entre les syllabes, lettre muette finale entre parenthèses.
 * Exemple : Le cha(t) cher/ch(e) sa chaus/sur(e)
 */
public final class LecteurProgramme {

    private static final int MAX_EXERCICES = 8;
    private static final int MAX_MOTS = 10;
    private static final int MAX_LETTRES = 40;

    private static final Pattern MOT = Pattern.compile("([^()]+)(?:\\(([^()/]+)\\))?");
    private static final String TATWEEL = "ـ";
    /** Lettres arabes qui ne s'attachent pas à la suivante. */
    private static final String SANS_LIAISON = "اأإآٱدذرزوؤةىء";

    private LecteurProgramme() {
    }

    /** @throws IllegalArgumentException avec un message affichable si la saisie est incorrecte */
    public static Programme lire(String langue, String son, String texte) {
        String code = "ar".equalsIgnoreCase(langue) ? "ar" : "fr";
        String sonPropre = son.strip();
        if (sonPropre.isEmpty() || sonPropre.length() > 20) {
            throw new IllegalArgumentException("Indiquez le son travaillé (20 caractères maximum).");
        }
        List<String> lignes = texte.lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
        if (lignes.isEmpty()) {
            throw new IllegalArgumentException("Ajoutez au moins un mot ou une phrase.");
        }
        if (lignes.size() > MAX_EXERCICES) {
            throw new IllegalArgumentException("Une séance contient " + MAX_EXERCICES + " exercices au maximum.");
        }
        List<List<Mot>> exercices = new ArrayList<>();
        for (String ligne : lignes) {
            String[] mots = ligne.split("\\s+");
            if (mots.length > MAX_MOTS) {
                throw new IllegalArgumentException("Un exercice contient " + MAX_MOTS + " mots au maximum : « " + ligne + " ».");
            }
            List<Mot> exercice = new ArrayList<>();
            for (String mot : mots) {
                exercice.add(lireMot(mot));
            }
            exercices.add(List.copyOf(exercice));
        }
        return new Programme(code, sonPropre, String.join("\n", lignes), List.copyOf(exercices));
    }

    private static Mot lireMot(String saisie) {
        Matcher m = MOT.matcher(saisie);
        if (saisie.length() > MAX_LETTRES || !m.matches()) {
            throw illisible(saisie);
        }
        List<String> syllabes = new ArrayList<>();
        for (String s : m.group(1).split("/", -1)) {
            if (s.isEmpty()) {
                throw illisible(saisie);
            }
            syllabes.add(s);
        }
        String muette = m.group(2) == null ? "" : m.group(2);
        String complet = String.join("", syllabes) + muette;

        // Écriture arabe : un trait de liaison garde les lettres attachées entre deux couleurs.
        for (int i = 0; i < syllabes.size() - 1; i++) {
            if (seLieALaSuivante(syllabes.get(i))) {
                syllabes.set(i, syllabes.get(i) + TATWEEL);
                syllabes.set(i + 1, TATWEEL + syllabes.get(i + 1));
            }
        }
        return new Mot(complet, List.copyOf(syllabes), muette);
    }

    private static boolean seLieALaSuivante(String syllabe) {
        for (int i = syllabe.length() - 1; i >= 0; i--) {
            char c = syllabe.charAt(i);
            if (Character.isLetter(c)) { // ignore les voyelles brèves (harakat)
                return Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC && SANS_LIAISON.indexOf(c) < 0;
            }
        }
        return false;
    }

    private static IllegalArgumentException illisible(String mot) {
        return new IllegalArgumentException("Le mot « " + mot
            + " » n'est pas lisible. Utilisez « / » entre les syllabes et des parenthèses pour la lettre muette finale.");
    }
}
