package tn.nutq.web.model;

import java.io.Serializable;

/** Textes libres écrits par l'orthophoniste pour les parents. Ils peuvent être vides, jamais null. */
public record InfosParents(String prochaineSeance, String message) implements Serializable {
}
