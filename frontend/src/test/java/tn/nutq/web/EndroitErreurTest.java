package tn.nutq.web;

import org.junit.jupiter.api.Test;
import tn.nutq.web.model.Retour;
import tn.nutq.web.model.Retour.Morceau;
import tn.nutq.web.model.Retour.MotAffiche;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Formule gratuite : seul l'endroit de l'erreur est souligné, jamais tout le mot. */
class EndroitErreurTest {

    @Test
    void seulesLesLettresRateesSontSoulignees() {
        assertEquals("[ch]apeau", endroits("remplace:ch", "juste:apeau"));
        assertEquals("ma[r]che", endroits("juste:ma", "oublie:r", "juste:che"));
        assertEquals("cha[t]", endroits("juste:chat", "ajoute:+t"));      // son ajouté à la fin
        assertEquals("[c]hat", endroits("ajoute:+a", "juste:chat"));      // son ajouté au début
        assertEquals("شَ[مْ]س", endroits("juste:شَمْ", "ajoute:+ا", "juste:س")); // la voyelle reste avec sa lettre
    }

    private static String endroits(String... morceaux) {
        List<Morceau> liste = Arrays.stream(morceaux).map(m -> m.split(":")).map(m -> new Morceau(m[0], m[1])).toList();
        Retour retour = new Retour("presque", "", List.of(new MotAffiche("", liste, "")), List.of(), "", "", "", "", "");
        return retour.endroitsDesErreurs().get(0).morceaux().stream()
            .map(m -> "souligne".equals(m.etat()) ? "[" + m.texte() + "]" : m.texte()).collect(Collectors.joining());
    }
}
