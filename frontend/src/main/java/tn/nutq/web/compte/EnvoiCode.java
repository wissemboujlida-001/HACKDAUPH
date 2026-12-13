package tn.nutq.web.compte;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Acheminement des codes de contact par SMTP ou SMS transactionnel. */
@Component
public class EnvoiCode {
    /** affiche : le code à montrer sur la page (démonstration), null s'il a vraiment été envoyé. */
    public record Envoi(String contactMasque, String affiche) {
        public boolean isDemonstration() {
            return affiche != null;
        }
    }

    private final CourrielVerification courrier;
    private final SmsTransactionnel sms;
    private final boolean demonstration;

    public EnvoiCode(CourrielVerification courrier, SmsTransactionnel sms,
                     @Value("${nutq.verification.demo:false}") boolean demonstration, Environment environnement) {
        this.courrier = courrier;
        this.sms = sms;
        this.demonstration = demonstration && DemonstrationLocale.liaisonLocale(environnement);
    }

    public boolean transportConfigure(ComptesEnBase.TypeContact type) {
        return type == ComptesEnBase.TypeContact.EMAIL ? courrier.configure() : sms.configure();
    }

    public boolean enDemonstration(ComptesEnBase.TypeContact type) {
        return demonstration && !transportConfigure(type);
    }

    public boolean disponible(ComptesEnBase.TypeContact type) {
        return demonstration || transportConfigure(type);
    }

    public Envoi envoyer(String contact, ComptesEnBase.TypeContact type, String code) {
        String masque = masquer(contact, type);
        if (transportConfigure(type)) {
            if (type == ComptesEnBase.TypeContact.EMAIL) {
                courrier.envoyer(contact, code);
            } else {
                sms.envoyer(contact, code);
            }
            return new Envoi(masque, null);
        }
        if (demonstration) return new Envoi(masque, code);
        throw new IllegalStateException(type == ComptesEnBase.TypeContact.EMAIL
            ? "La vérification par e-mail est momentanément indisponible."
            : "La vérification par SMS est momentanément indisponible.");
    }

    /** s***@exemple.tn, +2162*****56 : assez pour se reconnaître, sans tout montrer. */
    public static String masquer(String contact, ComptesEnBase.TypeContact type) {
        if (type == ComptesEnBase.TypeContact.EMAIL) {
            int a = contact.indexOf('@');
            return contact.charAt(0) + "***" + contact.substring(a);
        }
        int n = contact.length();
        int debut = Math.min(5, Math.max(2, n - 6));
        return contact.substring(0, debut) + "*".repeat(n - debut - 2) + contact.substring(n - 2);
    }
}
