package tn.nutq.web.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/** Tarif d'une activation simulée, en dinars tunisiens dans la configuration et en millimes dans l'historique. */
@Component
public class TarifPlus {
    private final Long millimes;

    public TarifPlus(@Value("${nutq.formule.prix:}") String prix) {
        if (prix.isBlank()) {
            millimes = null;
            return;
        }
        millimes = new BigDecimal(prix.strip().replace(',', '.')).movePointRight(3).longValueExact();
        if (millimes <= 0) {
            throw new IllegalArgumentException("Le prix de Nutq Plus doit être supérieur à zéro.");
        }
    }

    public boolean disponible() {
        return millimes != null;
    }

    public long montantMillimes() {
        if (!disponible()) {
            throw new IllegalArgumentException("Le tarif de Nutq Plus doit être défini pour confirmer ce paiement.");
        }
        return millimes;
    }

    public String formater(long montant) {
        return BigDecimal.valueOf(montant, 3).toPlainString().replace('.', ',') + " DT";
    }

    public String affichage() {
        return disponible() ? formater(montantMillimes()) : "Formule payante. Le tarif sera fixé après l’étude de marché.";
    }
}
