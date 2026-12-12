package tn.nutq.web.compte;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Envoie le code de vérification.
 * E-mail : par le serveur SMTP de spring.mail.* s'il est configuré (Gmail, Outlook, serveur de l'école...).
 * SMS : il faut un service payant (Twilio ou autre), pas encore branché.
 * Mode démonstration (nutq.verification.demo=true) : sans envoi possible, le code est affiché sur la page
 * et écrit dans le terminal du serveur. À désactiver avec de vraies familles.
 */
@Component
public class EnvoiCode {

    private static final Logger JOURNAL = LoggerFactory.getLogger(EnvoiCode.class);

    /** affiche : le code à montrer sur la page (démonstration), null s'il a vraiment été envoyé. */
    public record Envoi(String contactMasque, String affiche) {
        public boolean isDemonstration() {
            return affiche != null;
        }
    }

    private final ObjectProvider<JavaMailSender> courrier;
    private final String expediteur;
    private final boolean demonstration;

    public EnvoiCode(ObjectProvider<JavaMailSender> courrier,
                     @Value("${nutq.mail.expediteur:${spring.mail.username:}}") String expediteur,
                     @Value("${nutq.verification.demo:true}") boolean demonstration) {
        this.courrier = courrier;
        this.expediteur = expediteur;
        this.demonstration = demonstration;
    }

    /** @throws IllegalStateException avec un message affichable si le code ne peut pas être envoyé */
    public Envoi envoyer(String contact, ComptesEnBase.TypeContact type, String code) {
        String masque = masquer(contact, type);
        JavaMailSender smtp = courrier.getIfAvailable();
        if (type == ComptesEnBase.TypeContact.EMAIL && smtp != null) {
            try {
                SimpleMailMessage message = new SimpleMailMessage();
                if (!expediteur.isBlank()) {
                    message.setFrom(expediteur);
                }
                message.setTo(contact);
                message.setSubject("Votre code Nutq : " + code);
                message.setText("Bonjour,\n\nVotre code pour vérifier votre compte Nutq est : " + code
                    + "\n\nIl est valable 15 minutes. Si vous n'avez pas créé de compte, ignorez ce message.\n\nL'équipe Nutq");
                smtp.send(message);
                return new Envoi(masque, null);
            } catch (MailException e) {
                JOURNAL.warn("E-mail de vérification non envoyé : {}", e.getMessage());
                if (!demonstration) {
                    throw new IllegalStateException("L'e-mail n'a pas pu être envoyé. Réessayez dans un instant.");
                }
            }
        }
        if (!demonstration) {
            throw new IllegalStateException(type == ComptesEnBase.TypeContact.TELEPHONE
                ? "L'envoi par SMS n'est pas encore disponible. Utilisez une adresse e-mail."
                : "L'envoi d'e-mails n'est pas configuré sur ce serveur.");
        }
        JOURNAL.info("DÉMONSTRATION : code de vérification pour {} : {}", masque, code);
        return new Envoi(masque, code);
    }

    /** s***@exemple.tn, +2162*****56 : assez pour se reconnaître, sans tout montrer. */
    static String masquer(String contact, ComptesEnBase.TypeContact type) {
        if (type == ComptesEnBase.TypeContact.EMAIL) {
            int a = contact.indexOf('@');
            return contact.charAt(0) + "***" + contact.substring(a);
        }
        int n = contact.length();
        int debut = Math.min(5, Math.max(2, n - 6));
        return contact.substring(0, debut) + "*".repeat(n - debut - 2) + contact.substring(n - 2);
    }
}
