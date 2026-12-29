package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.investment.Investment;
import com.devfalco.nummia.investment.InvestmentType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class HoldingsTest {

    private static Investment investment(InvestmentType type, String subtype, String code, String name) {
        Investment i = new Investment();
        i.setType(type);
        i.setSubtype(subtype);
        i.setCode(code);
        i.setName(name);
        return i;
    }

    private static boolean covers(Holdings holdings, String title) {
        return holdings.cover(NewsTopic.of(title).orElseThrow(), title);
    }

    @Test
    void keepsNewsOfWhatThePersonHasAndOfItsClass() {
        Holdings h = Holdings.of(List.of(
                investment(InvestmentType.MUTUAL_FUND, null, "HGLG11", "FII CSHG LOG"),
                investment(InvestmentType.FIXED_INCOME, "TREASURY", null, "Tesouro Selic 2029")));

        assertThat(covers(h, "FII HGLG11 divulga novos dividendos")).isTrue();
        assertThat(h.citedIn("FII HGLG11 divulga novos dividendos")).containsExactly("HGLG11");
        assertThat(covers(h, "FIIs compram recorde de imóveis em 2026")).isTrue();
        assertThat(covers(h, "FII RBVA11 transforma imóvel bancário")).isFalse();
        assertThat(covers(h, "Calendário: FIIs HGLG11 e RBVA11 pagam hoje")).isTrue();
        assertThat(covers(h, "Tesouro Direto: taxas sobem")).isTrue();
        assertThat(covers(h, "Tesouro Selic ou poupança?")).isTrue();
        assertThat(covers(h, "Taxas do Tesouro IPCA+ recuam")).isFalse();
        assertThat(covers(h, "CDB de 100% do CDI vale a pena?")).isFalse();
        assertThat(covers(h, "Ibovespa sobe")).isFalse();
    }

    @Test
    void readsTheNamesUsedByBanksAndHandTypedOnes() {
        assertThat(Holdings.of(List.of(investment(InvestmentType.FIXED_INCOME, null, null, "NTN-B PRINC 2035"))).names())
                .containsExactly("Tesouro IPCA+");
        assertThat(Holdings.of(List.of(investment(InvestmentType.EQUITY, null, null, "petr4"))).names())
                .containsExactly("PETR4");
        // Sem saber qual título é, nenhum fica de fora.
        Holdings unknown = Holdings.of(List.of(investment(InvestmentType.FIXED_INCOME, null, null, "Meu Tesouro")));
        assertThat(covers(unknown, "Taxas do Tesouro IPCA+ recuam")).isTrue();
        assertThat(Holdings.of(List.of()).cover(NewsTopic.FII, "FIIs em alta")).isFalse();
    }
}
