package com.devfalco.nummia.investment;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

/** Troca os nomes técnicos que as instituições mandam pelos que a pessoa vê no app da corretora. */
final class OpenFinanceNames {

    /** Código internacional do título (ISIN), que a pessoa não usa: BRSTNCNTB7Y1. */
    private static final Pattern ISIN = Pattern.compile("BR[A-Z0-9]{9}\\d");
    /** "NU FINANCEIRA S.A. - SOCIEDADE DE CREDITO..." para em "NU FINANCEIRA". */
    private static final Pattern COMPANY_TAIL = Pattern.compile("\\s+(?:S\\.\\s?A\\.?|S/A)(?:\\s.*)?$",
            Pattern.CASE_INSENSITIVE);
    /** O menor vencimento do Renda+ (o de 2030 paga até 2049); depois, um a cada cinco anos. */
    private static final int FIRST_RETIREMENT_DUE = 2049;

    private OpenFinanceNames() {
    }

    static String name(String raw, InvestmentType type, String subtype, LocalDate due) {
        String name = raw == null || raw.isBlank() ? "Investimento" : raw.trim();
        if (type != InvestmentType.FIXED_INCOME) return name;
        if ("TREASURY".equals(subtype)) {
            String treasury = treasury(name.toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", " "), due);
            return treasury == null ? name : treasury;
        }
        String shorter = COMPANY_TAIL.matcher(name).replaceFirst("");
        return shorter.isBlank() ? name : shorter;
    }

    static String code(String raw, InvestmentType type) {
        if (raw == null || raw.isBlank()) return null;
        String code = raw.trim();
        return type == InvestmentType.FIXED_INCOME && ISIN.matcher(code).matches() ? null : code;
    }

    private static String treasury(String name, LocalDate due) {
        String year = due == null ? "" : " " + due.getYear();
        if (name.startsWith("NTN B1")) {
            if (due == null) return null;
            // O nome traz o ano em que os pagamentos começam: Renda+ paga por 20 anos; Educa+, por 5.
            int y = due.getYear();
            return y >= FIRST_RETIREMENT_DUE && (y - FIRST_RETIREMENT_DUE) % 5 == 0
                    ? "Tesouro Renda+ " + (y - 19) : "Tesouro Educa+ " + (y - 4);
        }
        if (name.startsWith("NTN B P")) return "Tesouro IPCA+" + year;
        if (name.equals("NTN B")) return "Tesouro IPCA+ com Juros Semestrais" + year;
        if (name.equals("NTN F")) return "Tesouro Prefixado com Juros Semestrais" + year;
        if (name.equals("LTN")) return "Tesouro Prefixado" + year;
        if (name.equals("LFT")) return "Tesouro Selic" + year;
        return null;
    }
}
