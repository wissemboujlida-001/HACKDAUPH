package tn.nutq.web.service;

import org.springframework.web.multipart.MultipartFile;
import tn.nutq.web.model.Mot;
import tn.nutq.web.model.ResultatAnalyse;

import java.util.List;

/** À fournir par le back-end : compare l'enregistrement de l'enfant aux mots attendus. */
public interface AnalyseVocaleService {

    /**
     * @param audio  enregistrement du navigateur (webm, mp4 ou ogg selon le navigateur, ou wav quand la bouche est filmée)
     * @param langue "fr" ou "ar"
     * @param etape  numéro de l'exercice, à partir de 1
     * @param essai  numéro de l'essai pour cet exercice, à partir de 1
     * @param mots   mots attendus, dans l'ordre
     * @return un résultat dont motsStatuts contient exactement un statut par mot attendu
     */
    ResultatAnalyse analyser(MultipartFile audio, String langue, int etape, int essai, List<Mot> mots);

    /**
     * Comme analyser, en précisant la formule de l'enfant.
     * @param plus Nutq Plus (payante) : le résultat peut contenir une vidéo YouTube de correction
     */
    default ResultatAnalyse analyser(MultipartFile audio, String langue, int etape, int essai, List<Mot> mots, boolean plus) {
        return analyser(audio, langue, etape, essai, mots);
    }

    /**
     * Comme analyser, avec ce qu'il faut pour juger comme la première version de Nutq.
     * @param son            son travaillé dans la séance (« ch », « ش ») : ses fautes comptent d'abord
     * @param niveauHabituel volume habituel de la voix de l'enfant (dB), null au début
     */
    default ResultatAnalyse analyser(MultipartFile audio, String langue, String son, int etape, int essai, List<Mot> mots,
                                     boolean plus, Double niveauHabituel) {
        return analyser(audio, langue, etape, essai, mots, plus);
    }
}
