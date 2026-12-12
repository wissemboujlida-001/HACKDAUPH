package tn.nutq.web.model;

import java.io.Serializable;

/** Aides à la lecture choisies par l'enfant. Toutes actives au départ. */
public record Aides(boolean syllabes, boolean espacement, boolean phraseEnAvant) implements Serializable {

    public static final Aides PAR_DEFAUT = new Aides(true, true, true);
}
