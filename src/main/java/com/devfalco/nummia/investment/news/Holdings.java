package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.investment.AssetClass;
import com.devfalco.nummia.investment.Investment;

import java.text.Normalizer;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * O que a pessoa tem na carteira, do jeito que aparece nas manchetes.
 *
 * @param topics assuntos das classes que ela tem
 * @param names  códigos de negociação (HGLG11) e tipos de título do Tesouro (Tesouro Selic)
 */
record Holdings(Set<NewsTopic> topics, Set<String> names) {

    private static final Pattern TICKER = Pattern.compile("\\b[A-Z]{4}(?:3[2-5]|39|11|[3-6])\\b");
    /** Tipo de título e como ele aparece no nome, sem acento e minúsculo. Renda+ e Educa+ vêm antes do IPCA. */
    private static final Map<String, Pattern> BONDS = new LinkedHashMap<>();

    static {
        BONDS.put("Tesouro Renda+", Pattern.compile("\\btesouro renda\\b"));
        BONDS.put("Tesouro Educa+", Pattern.compile("\\btesouro educa\\b"));
        BONDS.put("Tesouro Selic", Pattern.compile("\\btesouro selic\\b|\\blft\\b"));
        BONDS.put("Tesouro IPCA+", Pattern.compile("\\btesouro ipca\\b|\\bntn-?b\\b"));
        BONDS.put("Tesouro Prefixado", Pattern.compile("\\btesouro prefixado\\b|\\bltn\\b|\\bntn-?f\\b"));
    }

    static Holdings of(List<Investment> investments) {
        Set<NewsTopic> topics = EnumSet.noneOf(NewsTopic.class);
        Set<String> names = new LinkedHashSet<>();
        for (Investment i : investments) {
            String text = i.getCode() == null ? i.getName() : i.getCode() + " " + i.getName();
            switch (AssetClass.of(i)) {
                case REAL_ESTATE -> {
                    topics.add(NewsTopic.FII);
                    names.addAll(tickersIn(text.toUpperCase(Locale.ROOT)));
                }
                case STOCKS -> {
                    topics.add(NewsTopic.STOCKS);
                    names.addAll(tickersIn(text.toUpperCase(Locale.ROOT)));
                }
                case FIXED_INCOME -> {
                    Set<String> bonds = bondsIn(text);
                    boolean treasury = !bonds.isEmpty() || "TREASURY".equals(i.getSubtype())
                            || plain(text).contains("tesouro");
                    topics.add(treasury ? NewsTopic.TREASURY : NewsTopic.FIXED_INCOME);
                    names.addAll(bonds);
                }
                default -> {
                }
            }
        }
        return new Holdings(topics, names);
    }

    /** O que a manchete cita da carteira, para a pessoa ver por que a notícia é dela. */
    List<String> citedIn(String title) {
        return namesIn(title).stream().filter(names::contains).toList();
    }

    /**
     * Entra o que cita algo da carteira e o que fala em geral de uma classe que a pessoa tem.
     * Notícia só de um ativo que ela não tem (outro FII, outra ação, outro título) fica de fora.
     */
    boolean cover(NewsTopic topic, String title) {
        Set<String> cited = namesIn(title);
        if (cited.stream().anyMatch(names::contains)) return true;
        if (!topics.contains(topic)) return false;
        // Título do Tesouro cadastrado sem o tipo no nome: não dá para saber o que excluir.
        boolean unknownBond = topic == NewsTopic.TREASURY && names.stream().noneMatch(BONDS::containsKey);
        return cited.isEmpty() || unknownBond;
    }

    static Set<String> tickersIn(String text) {
        Set<String> found = new LinkedHashSet<>();
        TICKER.matcher(text).results().forEach(m -> found.add(m.group()));
        return found;
    }

    private static Set<String> bondsIn(String text) {
        String plain = plain(text);
        Set<String> found = new LinkedHashSet<>();
        BONDS.forEach((name, pattern) -> {
            if (pattern.matcher(plain).find()) found.add(name);
        });
        return found;
    }

    private static Set<String> namesIn(String title) {
        Set<String> found = tickersIn(title);
        found.addAll(bondsIn(title));
        return found;
    }

    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
