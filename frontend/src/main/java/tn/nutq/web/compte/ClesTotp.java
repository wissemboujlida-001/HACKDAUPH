package tn.nutq.web.compte;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;

/** La base contient les clés TOTP chiffrées. La clé maître provient du déploiement ou du fichier privé local. */
@Component
class ClesTotp {
    private static final SecureRandom ALEA = new SecureRandom();
    private final Path fichier;
    private SecretKeySpec maitresse;

    ClesTotp(@Value("${nutq.mfa.cle:}") String externe,
             @Value("${nutq.mfa.fichier:data/nutq-base-2fa.key}") String fichier) {
        this.fichier = Path.of(fichier).toAbsolutePath();
        if (!externe.isBlank()) {
            byte[] octets = Base64.getDecoder().decode(externe.strip());
            if (octets.length != 32) throw new IllegalArgumentException("Nutq attend une clé MFA de 32 octets en Base64.");
            maitresse = new SecretKeySpec(octets, "AES");
        }
    }

    private synchronized SecretKeySpec maitresse(boolean creationAutorisee) throws IOException {
        if (maitresse != null) return maitresse;
        if (creationAutorisee) Files.createDirectories(fichier.getParent());
        var options = EnumSet.of(StandardOpenOption.READ, StandardOpenOption.WRITE);
        if (creationAutorisee) options.add(StandardOpenOption.CREATE);
        try (FileChannel canal = FileChannel.open(fichier, options); FileLock verrou = canal.lock()) {
            ByteBuffer octets = ByteBuffer.allocate(32);
            if (canal.size() == 0 && creationAutorisee) {
                protegerFichier();
                ALEA.nextBytes(octets.array());
                while (octets.hasRemaining()) canal.write(octets);
                canal.force(true);
            } else {
                if (canal.size() != 32) throw new IOException("Fichier de clé MFA incomplet.");
                while (octets.hasRemaining() && canal.read(octets) >= 0) { /* lecture complète */ }
                if (octets.hasRemaining()) throw new IOException("Fichier de clé MFA incomplet.");
            }
            maitresse = new SecretKeySpec(octets.array(), "AES");
            return maitresse;
        }
    }

    private void protegerFichier() throws IOException {
        if (Files.getFileAttributeView(fichier, PosixFileAttributeView.class) != null) {
            Files.setPosixFilePermissions(fichier, PosixFilePermissions.fromString("rw-------"));
            return;
        }
        AclFileAttributeView acl = Files.getFileAttributeView(fichier, AclFileAttributeView.class);
        if (acl == null) throw new IOException("Configurez une clé MFA externe sur ce système.");
        var utilisateur = fichier.getFileSystem().getUserPrincipalLookupService()
            .lookupPrincipalByName(System.getProperty("user.name"));
        acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(utilisateur)
            .setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
    }

    String chiffrer(String cle, String compte, boolean creationAutorisee) {
        byte[] iv = new byte[12];
        ALEA.nextBytes(iv);
        try {
            Cipher aes = preparer(Cipher.ENCRYPT_MODE, iv, compte, creationAutorisee);
            byte[] chiffre = aes.doFinal(cle.getBytes(StandardCharsets.US_ASCII));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(iv.length + chiffre.length).put(iv).put(chiffre).array());
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("La clé maître MFA est indisponible.", e);
        }
    }

    String dechiffrer(String valeur, String compte) {
        ByteBuffer enveloppe = ByteBuffer.wrap(Base64.getDecoder().decode(valeur));
        byte[] iv = new byte[12];
        enveloppe.get(iv);
        byte[] chiffre = new byte[enveloppe.remaining()];
        enveloppe.get(chiffre);
        try {
            return new String(preparer(Cipher.DECRYPT_MODE, iv, compte, false).doFinal(chiffre), StandardCharsets.US_ASCII);
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Clé MFA illisible. Vérifiez la clé maître du déploiement.", e);
        }
    }

    private Cipher preparer(int mode, byte[] iv, String compte, boolean creationAutorisee) throws GeneralSecurityException, IOException {
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(mode, maitresse(creationAutorisee), new GCMParameterSpec(128, iv));
        aes.updateAAD(compte.getBytes(StandardCharsets.UTF_8));
        return aes;
    }
}
