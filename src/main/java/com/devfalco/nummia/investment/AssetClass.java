package com.devfalco.nummia.investment;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Classes usadas na divisão da carteira. Diferente de {@link InvestmentType}, separa FII de ação. */
public enum AssetClass {
    FIXED_INCOME("Renda fixa"),
    REAL_ESTATE("Fundos imobiliários"),
    STOCKS("Ações e ETFs"),
    /** FIIs, ações e ETFs juntos, quando a pessoa divide só em renda fixa e renda variável. */
    VARIABLE("Renda variável"),
    /** Outros fundos, previdência, COE, cripto... */
    OTHER("Outros");

    private static final Pattern REAL_ESTATE_NAME = Pattern.compile("\\bfiis?\\b|\\bimob");
    private static final Pattern TICKER_11 = Pattern.compile("^([A-Z]{4})11\\b");
    /** Units (pacotes de ações) também terminam em 11, como as cotas de FII. */
    private static final Set<String> UNITS = Set.of("ALUP", "BPAC", "ENGI", "IGTI", "KLBN", "PPLA", "RNEW", "SANB",
            "SAPR", "TAEE");

    private final String label;

    AssetClass(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Classe de um investimento da carteira. Nunca devolve {@link #VARIABLE}. */
    public static AssetClass of(Investment i) {
        String subtype = i.getSubtype() == null ? "" : i.getSubtype();
        if (subtype.equals("REAL_ESTATE_FUND")) return REAL_ESTATE;
        return switch (i.getType()) {
            case FIXED_INCOME -> FIXED_INCOME;
            case ETF -> STOCKS;
            case EQUITY -> subtype.isEmpty() && isRealEstate(i) ? REAL_ESTATE : STOCKS;
            // A planilha da B3 traz os FIIs na aba "Fundo de Investimento".
            case MUTUAL_FUND -> switch (subtype) {
                case "FIXED_INCOME_FUND" -> FIXED_INCOME;
                case "STOCK_FUND", "ETF_FUND" -> STOCKS;
                default -> hasRealEstateName(i) ? REAL_ESTATE : OTHER;
            };
            default -> OTHER;
        };
    }

    private static boolean hasRealEstateName(Investment i) {
        String name = Normalizer.normalize(i.getName(), Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
        return REAL_ESTATE_NAME.matcher(name).find();
    }

    private static boolean isRealEstate(Investment i) {
        if (hasRealEstateName(i)) return true;
        String ticker = (i.getCode() == null ? i.getName() : i.getCode()).trim().toUpperCase(Locale.ROOT);
        var m = TICKER_11.matcher(ticker);
        return m.find() && !UNITS.contains(m.group(1));
    }
}
