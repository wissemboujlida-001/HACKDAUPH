package tn.nutq.web.compte;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/** Envoie un code par SMTP à partir de l’adresse autorisée par le fournisseur. */
@Component
public class CourrielVerification {
    private static final Logger JOURNAL = LoggerFactory.getLogger(CourrielVerification.class);
    private final ObjectProvider<JavaMailSender> courrier;
    private final String expediteur;

    public CourrielVerification(ObjectProvider<JavaMailSender> courrier,
                               @Value("${nutq.mail.expediteur:${spring.mail.username:}}") String expediteur) {
        this.courrier = courrier;
        this.expediteur = expediteur.strip();
    }

    public boolean configure() {
        return !expediteur.isEmpty() || courrier.getIfAvailable() != null;
    }

    public void envoyer(String contact, String code) {
        JavaMailSender smtp = courrier.getIfAvailable();
        if (smtp == null) {
            throw new IllegalStateException("L’envoi des e-mails de vérification est indisponible.");
        }
        try {
            InternetAddress adresse = new InternetAddress(expediteur, true);
            adresse.validate();
            if (adresse.isGroup() || expediteur.contains("\r") || expediteur.contains("\n")) {
                throw new AddressException();
            }
        } catch (AddressException e) {
            JOURNAL.warn("Adresse d’expédition SMTP absente ou incorrecte (nutq.mail.expediteur).");
            throw new IllegalStateException("L’envoi des e-mails de vérification est indisponible.");
        }
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(expediteur);
        message.setTo(contact);
        message.setSubject("Vérifiez votre compte Nutq");
        message.setText("Bonjour,\n\nVotre code de vérification Nutq est " + code
            + ". Il est valable " + VerificationContact.VALIDITE.toMinutes()
            + " minutes. Saisissez-le sur la page de vérification de votre compte."
            + "\n\nSi vous n’avez pas demandé ce code, vous pouvez ignorer cet e-mail.\n\nL’équipe Nutq");
        try {
            smtp.send(message);
        } catch (MailException e) {
            JOURNAL.warn("Échec de livraison SMTP du code de vérification ({})", e.getClass().getSimpleName());
            throw new IllegalStateException("L’e-mail de vérification n’a pas pu être envoyé. Réessayez dans un instant.");
        }
    }
}
