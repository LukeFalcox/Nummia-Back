package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.pluggy.PluggyClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Formatos que a XP e o Nubank mandam pelo Open Finance, com valores fictícios. */
class OpenFinanceNamesTest {

    @ParameterizedTest
    @CsvSource({
            "NTN-B1, 2049-12-15, Tesouro Renda+ 2030",
            "NTN-B1, 2084-12-15, Tesouro Renda+ 2065",
            "NTN-B1, 2034-12-15, Tesouro Educa+ 2030",
            "NTN-B, 2037-05-15, Tesouro IPCA+ com Juros Semestrais 2037",
            "NTN-B PRINC, 2045-05-15, Tesouro IPCA+ 2045",
            "NTN-F, 2035-01-01, Tesouro Prefixado com Juros Semestrais 2035",
            "LTN, 2032-01-01, Tesouro Prefixado 2032",
            "LFT, 2031-03-01, Tesouro Selic 2031",
            "Tesouro Selic 2029, 2029-03-01, Tesouro Selic 2029",
    })
    void treasuryBondsGetTheirPublicName(String raw, LocalDate due, String expected) {
        assertThat(OpenFinanceNames.name(raw, InvestmentType.FIXED_INCOME, "TREASURY", due)).isEqualTo(expected);
    }

    @Test
    void realEstateFundSentAsStock() {
        assertThat(apply("PCIP11", "PCIP11", "EQUITY", "STOCK", "XP Banking").getSubtype()).isEqualTo("REAL_ESTATE_FUND");
        assertThat(apply("TAEE11", "TAEE11", "EQUITY", "STOCK", "XP Banking").getSubtype()).isEqualTo("STOCK");
        assertThat(apply("PETR4", "PETR4", "EQUITY", "STOCK", "XP Banking").getSubtype()).isEqualTo("STOCK");
    }

    @Test
    void bankBondIsShortGrossAndInTheRightBank() {
        Investment i = apply("CDB - NU FINANCEIRA S.A. - SOCIEDADE DE CREDITO, FINANCIAMENTO E INVESTIMENTO", null,
                "FIXED_INCOME", "CDB", "Nubank");
        assertThat(i.getName()).isEqualTo("CDB - NU FINANCEIRA");
        assertThat(i.getInstitution()).isEqualTo("Nubank");
        assertThat(i.getBalance()).isEqualByComparingTo("101");
    }

    @Test
    void isinIsNotShownAsCode() {
        assertThat(apply("NTN-B", "BRSTNCNTB7Y1", "FIXED_INCOME", "TREASURY", "XP Banking").getCode()).isNull();
    }

    private static Investment apply(String name, String code, String type, String subtype, String connection) {
        Investment i = new Investment();
        OpenFinanceService.apply(i, new PluggyClient.Investment("id", name, code, type, subtype, new BigDecimal("100"),
                new BigDecimal("101"), null, BigDecimal.ONE, null, null, null, null, "2030-01-01", "ACTIVE",
                "EMISSOR FICTICIO", null), connection);
        return i;
    }
}
