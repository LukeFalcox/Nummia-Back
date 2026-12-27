package com.devfalco.nummia.investment.news;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/** Assunto da notícia, decidido pelo título. A ordem vale: o primeiro que combina fica. */
public enum NewsTopic {
    FII("\\bfiis?\\b|\\bfundos? (de investimentos? )?imobiliarios?\\b|\\bifix\\b|\\bfiagros?\\b"),
    TREASURY("\\btesouro (direto|selic|ipca|prefixado|renda|educa|reserva)\\b|\\btesouro\\b.*\\btitulos?\\b|\\btitulos? publicos?\\b|\\bntn-?b\\b"),
    FIXED_INCOME("\\brenda fixa\\b|\\bcdbs?\\b|\\blc[ia]s?\\b|\\bcdi\\b|\\bdebentures?\\b|\\bpoupanca\\b"),
    STOCKS("\\bibovespa\\b|\\bb3\\b|\\bbolsa (de valores|brasileira)\\b|\\bdividendos?\\b|\\bproventos?\\b|\\bbdrs?\\b|\\betfs?\\b|\\b[a-z]{4}(3|4|5|6|11)\\b"),
    RATES("\\bselic\\b|\\bcopom\\b|\\bjuros\\b|\\bipca\\b|\\binflacao\\b|\\bboletim focus\\b");

    private final Pattern pattern;

    NewsTopic(String regex) {
        this.pattern = Pattern.compile(regex);
    }

    /** Vazio = o título não fala de investimentos, mesmo que o texto cite algum. */
    public static Optional<NewsTopic> of(String title) {
        String text = Normalizer.normalize(title, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        for (NewsTopic topic : values()) {
            if (topic.pattern.matcher(text).find()) return Optional.of(topic);
        }
        return Optional.empty();
    }
}
