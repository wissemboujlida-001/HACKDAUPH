package tn.nutq.web.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import tn.nutq.web.model.Mot;
import tn.nutq.web.model.ResultatAnalyse;
import tn.nutq.web.service.AnalyseVocaleService;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** DÉMO : l'audio n'est pas écouté, le résultat est écrit d'avance. */
@Service
@Profile("!backend")
public class AnalyseVocaleDemo implements AnalyseVocaleService {

    @Override
    public ResultatAnalyse analyser(MultipartFile audio, String langue, int etape, int essai, List<Mot> mots) {
        // Démo : le premier essai du premier exercice montre une correction.
        if (etape == 1 && essai == 1) {
            return correction(mots);
        }
        return new ResultatAnalyse(0.93, Collections.nCopies(mots.size(), "ok"),
            "ar".equals(langue) ? "مُمْتَاز! نَطَقْتَ كُلَّ الكَلِمَاتِ بِوُضُوحٍ وَهُدُوءٍ." : "Bravo ! Tu as bien prononcé tous les mots.",
            "Continue comme ça, à ton rythme !",
            false);
    }

    private ResultatAnalyse correction(List<Mot> mots) {
        int chat = mots.stream().map(Mot::complet).toList().indexOf("chat");
        int index = chat >= 0 ? chat : mots.size() - 1;
        List<String> statuts = new ArrayList<>(Collections.nCopies(mots.size(), "ok"));
        statuts.set(index, "erreur");

        if (chat >= 0) {
            return new ResultatAnalyse(0.91, statuts,
                "Presque ! Dans « chat », les lettres c + h font le son « ch » (comme dans شَمْسٌ), pas « s ».",
                "Astuce : mets ton doigt devant ta bouche et fais « chhh » pour sentir l'air chaud !",
                true);
        }
        return new ResultatAnalyse(0.91, statuts,
            "Presque ! On reprend ensemble le mot « " + mots.get(index).complet() + " ».",
            "Astuce : clique sur le mot pour l'écouter, puis répète-le doucement.",
            true);
    }
}
