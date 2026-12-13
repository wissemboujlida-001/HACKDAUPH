package tn.nutq.web.model;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;

/** Paiement de démonstration de Nutq Plus, avec la répartition applicable à sa confirmation. */
public record PaiementPlus(String patientId, String nomPatient, String compteOrthophoniste, LocalDateTime date,
                           Patient.OriginePlus origine, int taux, long montantMillimes, long gainMillimes)
        implements Serializable {

    public static PaiementPlus confirmer(Patient patient, String compteOrthophoniste, long montantMillimes) {
        int taux = switch (patient.originePlus()) {
            case CABINET -> 85;
            case PLATEFORME -> 60;
        };
        long gain = BigDecimal.valueOf(montantMillimes).multiply(BigDecimal.valueOf(taux, 2))
            .setScale(0, RoundingMode.HALF_UP).longValueExact();
        return new PaiementPlus(patient.id(), patient.prenom() + " " + patient.nom(), compteOrthophoniste,
            LocalDateTime.now(), patient.originePlus(), taux, montantMillimes, gain);
    }

    public long partNutqMillimes() {
        return montantMillimes - gainMillimes;
    }
}
