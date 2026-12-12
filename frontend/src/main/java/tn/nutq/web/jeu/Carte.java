package tn.nutq.web.jeu;

import tn.nutq.web.model.Seance;

import java.util.ArrayList;
import java.util.List;

/**
 * Carte de la séance, dessinée de bas en haut : une étape par exercice, puis le coffre.
 * x est en pourcentage de la largeur, y en pixels depuis le haut.
 */
public record Carte(int hauteur, List<Etape> etapes, Etape coffre, Etape mascotte, Etape precedente) {

    /** chemin : tracé SVG vers l'étape suivante, null pour le coffre. */
    public record Etape(int numero, int x, int y, int etoiles, boolean faite, boolean ouverte, String chemin) {
    }

    private static final int PAS = 140;
    private static final int[] SINUEUX = {50, 76, 50, 24};

    public static Carte de(Seance seance) {
        int total = seance.getProgramme().total();
        int hauteur = (total + 1) * PAS;
        List<Etape> points = new ArrayList<>();
        for (int i = 1; i <= total + 1; i++) {
            boolean coffre = i == total + 1;
            boolean ouverte = coffre ? seance.isToutFait() : i == 1 || seance.faite(i) || seance.faite(i - 1);
            points.add(new Etape(i, x(i), y(i, hauteur), seance.etoiles(i), !coffre && seance.faite(i), ouverte,
                coffre ? null : chemin(i, hauteur)));
        }
        int position = seance.isToutFait() ? total + 1 : seance.getProchaineEtape();
        return new Carte(hauteur, points.subList(0, total), points.get(total),
            points.get(position - 1), points.get(Math.max(0, position - 2)));
    }

    private static int x(int i) {
        return SINUEUX[(i - 1) % SINUEUX.length];
    }

    private static int y(int i, int hauteur) {
        return hauteur - PAS / 2 - (i - 1) * PAS;
    }

    private static String chemin(int i, int hauteur) {
        int milieu = y(i, hauteur) - PAS / 2;
        return "M%d %d C%d %d %d %d %d %d".formatted(x(i), y(i, hauteur), x(i), milieu, x(i + 1), milieu, x(i + 1), y(i + 1, hauteur));
    }
}
