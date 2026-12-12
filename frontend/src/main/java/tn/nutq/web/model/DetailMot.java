package tn.nutq.web.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.io.Serializable;
import java.util.List;

/**
 * Détail d'un mot analysé par le moteur IA, lettre par lettre. Gardé pour les statistiques de l'orthophoniste,
 * jamais envoyé au navigateur de l'enfant. Les noms suivent le JSON du moteur (champ details de POST /analyser).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DetailMot(String mot, String statut, boolean motSaute, List<String> sonsAttendus, List<String> entendu,
                        List<Faute> fautes) implements Serializable {

    /** Une faute : le son attendu, ce que l'enfant a dit à la place, et la phrase dite à l'enfant. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Faute(String son, String lettre, String sonDit, String lettreDite, String operation, String typeErreur,
                        int position, String message) implements Serializable {
    }
}
