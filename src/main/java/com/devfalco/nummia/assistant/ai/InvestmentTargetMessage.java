package com.devfalco.nummia.assistant.ai;

import com.devfalco.nummia.investment.AssetClass;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê a divisão da carteira escrita na conversa, como "50% renda fixa, 30% FIIs e 20% ações". */
public final class InvestmentTargetMessage {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private static final String CLASS = "(?<class>renda fixa|tesouro(?: direto)?|cdbs?|renda variavel"
            + "|fundos? imobiliarios?|fiis?|acoes|etfs?|bolsa|cripto(?:moedas?)?|bitcoin|previdencia|outros)\\b";
    private static final String PERCENT = "(?<percent>\\d{1,3}(?:[.,]\\d{1,2})?)\\s*(?:%|por cento)";
    private static final Pattern PERCENT_FIRST = Pattern.compile(
            PERCENT + "\\s*(?:(?:em|de|do|da|dos|das|para|pra|no|na|nos|nas)\\s+)?" + CLASS);
    private static final Pattern CLASS_FIRST = Pattern.compile(
            "\\b" + CLASS + "\\s*(?:[:=-]|com|em)?\\s*" + PERCENT);
    private static final Pattern CLEAR = Pattern.compile("\\b(apag|remov|exclu|tir|esquec)\\w*\\b.*\\bdivisao\\b");

    private InvestmentTargetMessage() {
    }

    /** A divisão escrita na mensagem, some ela 100% ou não. Vazio se a mensagem não traz uma divisão. */
    static Optional<Map<AssetClass, BigDecimal>> read(String message) {
        String q = LocalAiClient.normalize(message);
        int percentAt = q.indexOf('%') < 0 ? q.indexOf("por cento") : q.indexOf('%');
        if (percentAt < 0) return Optional.empty();
        Matcher first = Pattern.compile("\\b" + CLASS).matcher(q);
        boolean classFirst = first.find() && first.start() < percentAt;

        Map<AssetClass, BigDecimal> found = new EnumMap<>(AssetClass.class);
        Matcher m = (classFirst ? CLASS_FIRST : PERCENT_FIRST).matcher(q);
        while (m.find()) {
            BigDecimal percent = new BigDecimal(m.group("percent").replace(',', '.'));
            // "110% do CDI" é a taxa de um título, não um pedaço da carteira.
            if (percent.signum() <= 0 || percent.compareTo(HUNDRED) > 0) return Optional.empty();
            found.merge(assetClass(m.group("class")), percent, BigDecimal::add);
        }
        BigDecimal variable = found.get(AssetClass.VARIABLE);
        if (variable != null && (found.containsKey(AssetClass.REAL_ESTATE) || found.containsKey(AssetClass.STOCKS))) {
            // "30% FIIs e 20% renda variável": a renda variável é o que não é FII.
            found.remove(AssetClass.VARIABLE);
            found.merge(AssetClass.STOCKS, variable, BigDecimal::add);
        }
        boolean single = found.size() == 1 && !q.contains("divisao") && !isComplete(found);
        return found.isEmpty() || single ? Optional.empty() : Optional.of(found);
    }

    static boolean isComplete(Map<AssetClass, BigDecimal> target) {
        return sum(target).compareTo(HUNDRED) == 0;
    }

    static BigDecimal sum(Map<AssetClass, BigDecimal> target) {
        return target.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    static boolean isClear(String message) {
        return CLEAR.matcher(LocalAiClient.normalize(message)).find();
    }

    /** O que gravar: a nova divisão, um mapa vazio para apagar, ou nada a mudar. */
    public static Optional<Map<AssetClass, BigDecimal>> change(String message) {
        if (isClear(message)) return Optional.of(Map.of());
        return read(message).filter(InvestmentTargetMessage::isComplete);
    }

    private static AssetClass assetClass(String text) {
        if (text.equals("renda variavel")) return AssetClass.VARIABLE;
        if (text.startsWith("renda") || text.startsWith("tesouro") || text.startsWith("cdb")) return AssetClass.FIXED_INCOME;
        if (text.startsWith("fundo") || text.startsWith("fii")) return AssetClass.REAL_ESTATE;
        if (text.startsWith("ac") || text.startsWith("etf") || text.equals("bolsa")) return AssetClass.STOCKS;
        return AssetClass.OTHER;
    }
}
