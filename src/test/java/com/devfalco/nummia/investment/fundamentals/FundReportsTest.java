package com.devfalco.nummia.investment.fundamentals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;

class FundReportsTest {

    private static final String GENERAL = "inf_mensal_fii_geral";
    private static final String EXTRA = "inf_mensal_fii_complemento";
    private static final String ASSETS = "inf_mensal_fii_ativo_passivo";
    private static final String BUILDINGS = "inf_trimestral_fii_imovel";

    @TempDir
    private Path folder;

    private final CvmZips monthly = new CvmZips()
            .table(GENERAL, "Tipo_Fundo_Classe;CNPJ_Fundo_Classe;Data_Referencia;Versao;Nome_Fundo_Classe;Data_Funcionamento;"
                    + "Codigo_ISIN;Segmento_Atuacao;Tipo_Gestao;Mercado_Negociacao_Bolsa;Nome_Administrador;Publico_Alvo;Prazo_Duracao;Data_Prazo_Duracao")
            .table(EXTRA, "CNPJ_Fundo_Classe;Data_Referencia;Versao;Total_Numero_Cotistas;Patrimonio_Liquido;Cotas_Emitidas;"
                    + "Valor_Patrimonial_Cotas;Percentual_Dividend_Yield_Mes;Percentual_Despesas_Taxa_Administracao")
            .table(ASSETS, "CNPJ_Fundo_Classe;Data_Referencia;Versao;Total_Necessidades_Liquidez;Total_Investido;"
                    + "Direitos_Bens_Imoveis;FII;CRI;CRI_CRA;Rendimentos_Distribuir");
    private final CvmZips quarterly = new CvmZips()
            .table(BUILDINGS, "CNPJ_Fundo_Classe;Data_Referencia;Versao;Classe;Nome_Imovel;Area;Percentual_Vacancia;"
                    + "Percentual_Receitas_FII");

    /** Doze meses de informe, de dezembro de 2025 a novembro de 2026. */
    private void fund(String cnpj, String ticker, int firstMonth, IntFunction<String> yield) {
        for (int m = firstMonth; m < 12; m++) {
            String date = YearMonth.of(2025, 12).plusMonths(m) + "-01";
            monthly.row(GENERAL, "Classe", cnpj, date, 1, "Fundo São João", "2015-03-02", "BR" + ticker + "CTF004",
                    "Logística", "Ativa", "S", "Administradora", "INVESTIDORES EM GERAL", "Determinado", "2040-01-31");
            monthly.row(EXTRA, cnpj, date, 1, 1500, 1_000_000 + m * 10_000, 10_000, 100 + m, yield.apply(m), 0.0008);
        }
    }

    private Map<String, FundData> parse() throws Exception {
        try (var m = monthly.open(folder); var q = quarterly.open(folder)) {
            return FundReports.parse(List.of(m), q);
        }
    }

    @Test
    void readsTheLastMonthAndTheYear() throws Exception {
        fund("A", "AAAA", 0, m -> "0.008");
        monthly.row(ASSETS, "A", "2026-10-01", 1, 0, 100, 0, 100, 0, 0);
        monthly.row(ASSETS, "A", "2026-11-01", 1, 100, 900, 600, 200, "", 50, 8800);
        quarterly.row(BUILDINGS, "A", "2026-06-30", 1, "Imóveis para renda acabados", "Vendido", 10, 0.5, 1)
                .row(BUILDINGS, "A", "2026-09-30", 1, "Imóveis para renda acabados", "Galpão 1", 300, 0, 0.3)
                .row(BUILDINGS, "A", "2026-09-30", 1, "Imóveis para renda acabados", "Galpão 2", 100, 0.2, 0.6)
                .row(BUILDINGS, "A", "2026-09-30", 1, "Imóveis para renda em construção", "Obra", 100, 1, 0);

        FundData f = parse().get("AAAA11");
        assertThat(f.name()).isEqualTo("Fundo São João");
        assertThat(f.referenceDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(f.unitValue()).isEqualByComparingTo("111");
        assertThat(f.holders()).isEqualTo(1500);
        assertThat(f.dividendYield12()).isEqualByComparingTo("9.6");
        assertThat(f.unitValueHistory()).hasSize(12);
        assertThat(f.unitValueHistory().getFirst().month()).isEqualTo("2025-12");
        assertThat(f.composition()).extracting(s -> s.kind() + " " + s.percent())
                .containsExactly("PROPERTIES 60.0", "FUNDS 20.0", "CASH 10.0", "CREDIT 5.0", "OTHER 5.0");
        assertThat(f.cnpj()).isEqualTo("A");
        assertThat(f.investors()).isEqualTo("INVESTIDORES EM GERAL");
        assertThat(f.termEnd()).isEqualTo(LocalDate.of(2040, 1, 31));
        assertThat(f.administrationFee12()).isEqualByComparingTo("0.96");
        // 0,8% da cota de outubro (110), igual a 8.800 a distribuir por 10.000 cotas.
        assertThat(f.lastIncome().month()).isEqualTo("2026-11");
        assertThat(f.lastIncome().value()).isEqualByComparingTo("0.88");
        assertThat(f.properties().count()).isEqualTo(2);
        assertThat(f.properties().vacancy()).isEqualByComparingTo("5");
        assertThat(f.properties().largest().getFirst().name()).isEqualTo("Galpão 2");
    }

    @Test
    void leavesOutNumbersThatDoNotAddUp() throws Exception {
        fund("A", "AAAA", 0, m -> m == 3 ? "-0.0587" : "0.008");
        fund("B", "BBBB", 0, m -> m == 3 ? "0.67" : "0.008");
        fund("C", "CCCC", 2, m -> "0.008");
        // Informe reapresentado com a cota errada: 1,11 em vez de 111.
        monthly.row(EXTRA, "C", "2026-11-01", 2, 1500, 1_110_000, 10_000, 1.11, 0.008);
        // Diz que rendeu 0,8%, mas separou o dobro para distribuir.
        monthly.row(ASSETS, "A", "2026-11-01", 1, 0, 100, 0, 100, 0, 0, 17600);
        quarterly.row(BUILDINGS, "A", "2026-09-30", 1, "Imóveis para renda acabados", "Shopping", 300, 1, 0.5);

        Map<String, FundData> all = parse();
        assertThat(all.get("AAAA11").dividendYield12()).isNull();
        assertThat(all.get("AAAA11").lastIncome()).isNull();
        assertThat(all.get("BBBB11").dividendYield12()).isNull();
        assertThat(all.get("CCCC11").dividendYield12()).isNull();
        assertThat(all.get("CCCC11").unitValue()).isNull();
        assertThat(all.get("AAAA11").properties().vacancy()).isNull();
        assertThat(all.get("AAAA11").properties().count()).isEqualTo(1);
    }

    @Test
    void findsTheRightOwnerOfEachCode() throws Exception {
        fund("A", "AAAA", 0, m -> "0.008");
        fund("COPIA", "AAAA", 5, m -> "0.02");
        fund("B", "BBBB", 0, m -> "0.008");
        fund("C", "BBBB", 0, m -> "0.008");
        fund("D", "MALL", 0, m -> "0.008");
        Map<String, FundData> all = parse();
        assertThat(all.get("AAAA11").dividendYield12()).isEqualByComparingTo("9.6");
        // Dois fundos com o mesmo código desde o começo: nenhum dos dois.
        assertThat(all).doesNotContainKey("BBBB11");
        // Trocou de código na bolsa e manteve o ISIN antigo.
        assertThat(all.get("PMLL11")).isEqualTo(all.get("MALL11")).isNotNull();
    }
}
