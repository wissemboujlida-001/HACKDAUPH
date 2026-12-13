package tn.nutq.web.compte;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Un numéro national à huit chiffres est tunisien. Les autres pays nécessitent un indicatif explicite. */
public final class ContactTelephone {
    private static final Pattern SEPARATEURS = Pattern.compile("[\\p{Zs}().-]");
    private static final Pattern NATIONAL = Pattern.compile("[1-9][0-9]{7}");
    private static final Pattern E164 = Pattern.compile("\\+[1-9][0-9]{7,14}");

    private ContactTelephone() {}

    public static Optional<String> international(String saisie) {
        if (saisie == null || saisie.length() > 60) return Optional.empty();
        String compact = SEPARATEURS.matcher(saisie.strip()).replaceAll("");
        StringBuilder chiffres = new StringBuilder();
        compact.codePoints().forEach(c -> {
            int valeur = Character.digit(c, 10);
            chiffres.appendCodePoint(valeur >= 0 ? '0' + valeur : c);
        });
        String numero = chiffres.toString();
        if (numero.startsWith("00")) {
            numero = "+" + numero.substring(2);
        } else if (NATIONAL.matcher(numero).matches()) {
            numero = "+216" + numero;
        } else if (numero.length() == 11 && numero.startsWith("216")) {
            numero = "+" + numero;
        }
        if (!E164.matcher(numero).matches()) return Optional.empty();
        if (numero.startsWith("+216") && !NATIONAL.matcher(numero.substring(4)).matches()) return Optional.empty();
        return Optional.of(numero);
    }

    /** Formes sans séparateur qui pouvaient être enregistrées avant la normalisation. */
    static List<String> anciennesFormes(String international) {
        String chiffres = international.substring(1);
        List<String> formes = new ArrayList<>(List.of(international, "00" + chiffres));
        if (chiffres.length() > 8) formes.add(chiffres);
        if (international.startsWith("+216")) formes.add(international.substring(4));
        return formes;
    }
}
