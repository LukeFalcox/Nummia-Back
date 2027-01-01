package com.devfalco.nummia.transaction;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Diz se duas descrições parecem ser do mesmo lançamento, escritas de formas diferentes. */
public final class SimilarDescription {

    /** Palavras de todo extrato, que não dizem de que lançamento se trata. */
    private static final Set<String> GENERIC = Set.of("transferencia", "enviada", "recebida", "enviado", "recebido",
            "pelo", "pela", "para", "pix", "ted", "doc", "compra", "debito", "credito", "cartao", "conta", "banco",
            "agencia", "ltda", "com", "dos", "das", "via");

    private SimilarDescription() {
    }

    /** Pelo menos metade das palavras da descrição mais curta aparece na outra. */
    public static boolean similar(String a, String b) {
        Set<String> x = words(a), y = words(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        long shared = x.stream().filter(y::contains).count();
        return shared * 2 >= Math.min(x.size(), y.size());
    }

    private static Set<String> words(String text) {
        String plain = Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[\"']", "");
        return Arrays.stream(plain.split("[^a-z0-9]+"))
                .filter(w -> w.length() >= 3 && !GENERIC.contains(w) && !w.chars().allMatch(Character::isDigit))
                .collect(Collectors.toSet());
    }
}
