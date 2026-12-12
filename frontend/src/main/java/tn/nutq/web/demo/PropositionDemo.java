package tn.nutq.web.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.service.PropositionService;

import java.util.List;
import java.util.Map;

/** DÉMO : les propositions viennent de cette liste, aucune IA n'est appelée. */
@Service
@Profile("!backend")
public class PropositionDemo implements PropositionService {

    private static final Map<String, List<String>> EXEMPLES = Map.ofEntries(
        Map.entry("fr|ch|mots", List.of("cha/peau", "che/val", "va/ch(e)", "bou/ch(e)", "di/man/ch(e)")),
        Map.entry("fr|ch|phrases", List.of("Le che/val mar/ch(e)", "La va/ch(e) cher/ch(e) son cham(p)")),
        Map.entry("fr|s|mots", List.of("sa/lad(e)", "so/leil", "sou/ri(s)", "tas/s(e)", "gar/çon")),
        Map.entry("fr|s|phrases", List.of("La sou/ri(s) sau/t(e)", "Le gar/çon sa/lu(e) le so/leil")),
        Map.entry("fr|r|mots", List.of("ra(t)", "rou/g(e)", "ro/b(e)", "ca/ro/tt(e)", "four/mi")),
        Map.entry("fr|r|phrases", List.of("Le ra(t) ri(t)", "La ro/b(e) est rou/g(e)")),
        Map.entry("ar|ش|mots", List.of("شَمْ/سٌ", "شَ/جَ/رَ/ةٌ", "فَ/رَا/شَ/ةٌ", "عُشٌّ")),
        Map.entry("ar|ش|phrases", List.of("الشَّمْ/سُ مُشْ/رِ/قَ/ةٌ")),
        Map.entry("ar|س|mots", List.of("سَ/مَ/كٌ", "سَ/مَا/ءٌ", "مَدْ/رَ/سَ/ةٌ", "شَمْ/سٌ")),
        Map.entry("ar|س|phrases", List.of("السَّ/مَ/كُ فِي المَا/ءِ"))
    );

    @Override
    public List<String> proposer(String langue, String son, String type) {
        return EXEMPLES.getOrDefault(langue + "|" + son.strip().toLowerCase() + "|" + type, List.of());
    }
}
