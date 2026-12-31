package com.devfalco.nummia.investment.fundamentals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CompanyReportsTest {

    private static final String A = "11.111.111/0001-11";
    private static final String B = "22.222.222/0001-22";
    private static final String DRE = "CNPJ_CIA;DT_REFER;VERSAO;MOEDA;ESCALA_MOEDA;ORDEM_EXERC;DT_INI_EXERC;DT_FIM_EXERC;"
            + "CD_CONTA;DS_CONTA;VL_CONTA";
    private static final String BPP = "CNPJ_CIA;DT_REFER;VERSAO;MOEDA;ESCALA_MOEDA;ORDEM_EXERC;DT_FIM_EXERC;"
            + "CD_CONTA;DS_CONTA;VL_CONTA";

    @TempDir
    private Path folder;

    private final CvmZips registry = new CvmZips()
            .table("fca_cia_aberta_valor_mobiliario", "CNPJ_Companhia;Valor_Mobiliario;Codigo_Negociacao;Composicao_BDR_Unit;"
                    + "Data_Fim_Negociacao;Data_Fim_Listagem")
            .table("fca_cia_aberta_geral", "CNPJ_Companhia;Nome_Empresarial;Setor_Atividade");
    private final CvmZips itr = statements("itr");
    private final CvmZips dfp = statements("dfp");

    private static CvmZips statements(String prefix) {
        CvmZips zip = new CvmZips();
        for (String s : List.of("_con", "_ind")) {
            zip.table(prefix + "_cia_aberta_DRE" + s, DRE).table(prefix + "_cia_aberta_BPP" + s, BPP)
                    .table(prefix + "_cia_aberta_DFC_MD" + s, DRE).table(prefix + "_cia_aberta_DFC_MI" + s, DRE);
        }
        return zip.table(prefix + "_cia_aberta_composicao_capital",
                "CNPJ_CIA;DT_REFER;VERSAO;QT_ACAO_TOTAL_CAP_INTEGR;QT_ACAO_TOTAL_TESOURO");
    }

    @BeforeEach
    void registry() {
        registry.row("fca_cia_aberta_geral", A, "ALFA S.A.", "Energia Elétrica")
                .row("fca_cia_aberta_geral", B, "BETA S.A.", "")
                .row("fca_cia_aberta_valor_mobiliario", A, "Ações Ordinárias", "ALF43", "", "", "")
                .row("fca_cia_aberta_valor_mobiliario", A, "Units", "ALF411", "1 ON + 2 PN", "", "")
                .row("fca_cia_aberta_valor_mobiliario", A, "Ações Ordinárias", "VELH3", "", "2020-01-01", "")
                .row("fca_cia_aberta_valor_mobiliario", B, "Ações Ordinárias", "BETA3", "", "", "");
    }

    /** Lucro e receita em milhares de reais, como nos arquivos. */
    private static void result(CvmZips zip, String table, String cnpj, String ref, String order, String start, String end,
                               int revenue, int profit, String perShare) {
        Object[][] accounts = {{"3.01", "Receita de Venda de Bens e/ou Serviços", revenue},
                {"3.09", "Resultado Líquido das Operações Continuadas", 1},
                {"3.11", "Lucro/Prejuízo Consolidado do Período", profit + 10},
                {"3.11.01", "Atribuído a Sócios da Empresa Controladora", profit},
                {"3.99.01.01", "ON", perShare}};
        for (Object[] a : accounts) {
            zip.row(table, cnpj, ref, 1, "REAL", "MIL", order, start, end, a[0], a[1], a[2]);
        }
    }

    private void company(String cnpj, String suffix, long shares, String... perShare) {
        String dre = "itr_cia_aberta_DRE" + suffix;
        result(itr, dre, cnpj, "2026-09-30", "ÚLTIMO", "2026-01-01", "2026-09-30", 900, 90, perShare[0]);
        result(itr, dre, cnpj, "2026-09-30", "ÚLTIMO", "2026-07-01", "2026-09-30", 300, 30, "0");
        result(itr, dre, cnpj, "2026-09-30", "PENÚLTIMO", "2025-01-01", "2025-09-30", 700, 70, "0");
        result(itr, dre, cnpj, "2026-09-30", "PENÚLTIMO", "2025-07-01", "2025-09-30", 200, 20, "0");
        result(dfp, "dfp_cia_aberta_DRE" + suffix, cnpj, "2025-12-31", "ÚLTIMO", "2025-01-01", "2025-12-31", 800, 80, perShare[1]);
        itr.row("itr_cia_aberta_BPP" + suffix, cnpj, "2026-09-30", 1, "REAL", "MIL", "PENÚLTIMO", "2025-12-31", "2.03",
                "Patrimônio Líquido Consolidado", 1)
                .row("itr_cia_aberta_BPP" + suffix, cnpj, "2026-09-30", 1, "REAL", "MIL", "ÚLTIMO", "2026-09-30", "2.03",
                        "Patrimônio Líquido Consolidado", 520)
                .row("itr_cia_aberta_BPP" + suffix, cnpj, "2026-09-30", 1, "REAL", "MIL", "ÚLTIMO", "2026-09-30", "2.03.09",
                        "Participação dos Acionistas Não Controladores", 20)
                .row("itr_cia_aberta_composicao_capital", cnpj, "2026-09-30", 1, shares, 0);
    }

    private static void dividends(CvmZips zip, String prefix, String ref, String order, String start, String end, int paid) {
        Object[][] accounts = {{"6.03.01", "Dividendos e juros sobre o capital próprio pagos", paid},
                {"6.03.02", "Dividendos pagos a acionistas não controladores", -500},
                {"6.03.03", "Captação de empréstimos", 900},
                {"6.03.01.01", "Dividendos pagos", paid}};
        for (Object[] a : accounts) {
            zip.row(prefix + "_cia_aberta_DFC_MI_con", A, ref, 1, "REAL", "MIL", order, start, end, a[0], a[1], a[2]);
        }
    }

    private Map<String, CompanyData> parse() throws Exception {
        try (var f = registry.open(folder); var i = itr.open(folder); var d = dfp.open(folder)) {
            return CompanyReports.parse(List.of(f), List.of(i), List.of(d));
        }
    }

    @Test
    void addsTheLastTwelveMonths() throws Exception {
        company(A, "_con", 50_000, "1.8", "0");
        dividends(itr, "itr", "2026-09-30", "ÚLTIMO", "2026-01-01", "2026-09-30", -40);
        dividends(itr, "itr", "2026-09-30", "PENÚLTIMO", "2025-01-01", "2025-09-30", -20);
        dividends(dfp, "dfp", "2025-12-31", "ÚLTIMO", "2025-01-01", "2025-12-31", -30);
        Map<String, CompanyData> all = parse();
        CompanyData c = all.get("ALF43");
        // 80 do ano + 90 até setembro - 70 até setembro do ano passado.
        assertThat(c.netIncome12()).isEqualByComparingTo("100000");
        assertThat(c.revenue12()).isEqualByComparingTo("1000000");
        assertThat(c.equity()).isEqualByComparingTo("500000");
        assertThat(c.returnOnEquity()).isEqualByComparingTo("20");
        assertThat(c.netMargin()).isEqualByComparingTo("10");
        assertThat(c.earningsPerShare()).isEqualByComparingTo("2");
        assertThat(c.bookValuePerShare()).isEqualByComparingTo("10");
        // 30 do ano + 40 até setembro - 20 até setembro do ano passado, por 50 mil ações.
        assertThat(c.dividendsPerShare12()).isEqualByComparingTo("1");
        assertThat(c.sector()).isEqualTo("Energia Elétrica");
        // A unit tem três ações.
        assertThat(all.get("ALF411").earningsPerShare()).isEqualByComparingTo("6");
        assertThat(all).doesNotContainKeys("VELH3", "BETA3");
    }

    @Test
    void checksTheNumberOfSharesAgainstThePublishedEarnings() throws Exception {
        company(A, "_con", 50, "1.8", "0"); // em milhares, sem dizer
        company(B, "_ind", 50_000, "0.2", "0.3"); // não bate em escala nenhuma
        Map<String, CompanyData> all = parse();
        assertThat(all.get("ALF43").earningsPerShare()).isEqualByComparingTo("2");
        assertThat(all.get("BETA3").earningsPerShare()).isNull();
        assertThat(all.get("BETA3").bookValuePerShare()).isNull();
        assertThat(all.get("BETA3").returnOnEquity()).isEqualByComparingTo("20");
    }

    @Test
    void understandsHowManySharesAUnitHas() {
        assertThat(CompanyReports.unitShares("1 ON e 4 PN")).isEqualTo(5);
        assertThat(CompanyReports.unitShares("1 KLBN3 + 4 KLBN4")).isEqualTo(5);
        assertThat(CompanyReports.unitShares("1 ação ordinária e 4 ações preferenciais")).isEqualTo(5);
        assertThat(CompanyReports.unitShares("1 ON E 2 PNA")).isEqualTo(3);
        assertThat(CompanyReports.unitShares("1 PN + 3 Recibos de Subscrição")).isZero();
        assertThat(CompanyReports.unitShares("")).isZero();
    }
}
