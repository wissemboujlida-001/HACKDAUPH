package tn.nutq.web.model;

import java.io.Serializable;
import java.util.List;

/** Mot affiché : texte complet, syllabes à colorer et lettre muette finale ("" s'il n'y en a pas). */
public record Mot(String complet, List<String> syllabes, String muette) implements Serializable {
}
