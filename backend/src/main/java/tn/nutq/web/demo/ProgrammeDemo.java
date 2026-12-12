package tn.nutq.web.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import tn.nutq.web.model.Programme;
import tn.nutq.web.saisie.LecteurProgramme;
import tn.nutq.web.service.ProgrammeService;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** DÉMO : gardé en mémoire, on revient aux exemples ci-dessous au redémarrage. */
@Service
@Profile("!backend")
public class ProgrammeDemo implements ProgrammeService {

    /** Donné à un patient tant que son orthophoniste n'a rien choisi. */
    private static final Map<String, Programme> EXEMPLES = Map.of(
        "fr", LecteurProgramme.lire("fr", "ch", """
            Le cha(t) cher/ch(e) sa chaus/sur(e)
            Le chien mar/ch(e) dan(s) le cham(p)
            Char/lott(e) a/chèt(e) un(e) ma/chin(e)"""),
        "ar", LecteurProgramme.lire("ar", "ش", """
            تُشْ/رِ/قُ الشَّ/مْ/سُ فِي الصَّ/بَا/حِ
            شَ/رِ/بَ الشَّا/بُّ الشَّا/يَ
            العُ/شُّ فَوْ/قَ الشَّ/جَ/رَ/ةِ"""));

    private final Map<String, Programme> programmes = new ConcurrentHashMap<>();

    public ProgrammeDemo() {
        enregistrer(PatientDemo.LINA.id(), LecteurProgramme.lire("fr", "r", """
            rou/g(e)
            Le ra(t) rit
            La rou(e) tour/n(e)
            Un gro(s) ro/bo(t)"""));
    }

    @Override
    public Programme programme(String patientId, String langue) {
        String connue = "ar".equalsIgnoreCase(langue) ? "ar" : "fr";
        return programmes.getOrDefault(cle(patientId, connue), EXEMPLES.get(connue));
    }

    @Override
    public void enregistrer(String patientId, Programme programme) {
        programmes.put(cle(patientId, programme.langue()), programme);
    }

    private static String cle(String patientId, String langue) {
        return patientId + "-" + langue;
    }
}
