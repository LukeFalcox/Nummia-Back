package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StatementParserTest {

    private static StatementParser.Result parse(String text) {
        return StatementParser.parse(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void ofxSgmlWithoutClosingTags() {
        String ofx = """
                OFXHEADER:100
                DATA:OFXSGML
                CHARSET:1252

                <OFX><BANKMSGSRSV1><STMTTRNRS><STMTRS><BANKTRANLIST>
                <STMTTRN>
                <TRNTYPE>DEBIT
                <DTPOSTED>20261203120000[-3:BRT]
                <TRNAMT>-45.90
                <FITID>1
                <MEMO>COMPRA IFOOD
                <STMTTRN>
                <TRNTYPE>CREDIT
                <DTPOSTED>20261205
                <TRNAMT>3500.00
                <FITID>2
                <NAME>SALARIO EMPRESA
                </BANKTRANLIST></STMTRS></STMTTRNRS></BANKMSGSRSV1></OFX>
                """;
        var result = StatementParser.parse(ofx.getBytes(Charset.forName("windows-1252")));
        assertThat(result.format()).isEqualTo(StatementParser.Format.OFX);
        assertThat(result.rows()).containsExactly(
                new StatementParser.Row(LocalDate.of(2026, 12, 3), "COMPRA IFOOD", new BigDecimal("-45.90")),
                new StatementParser.Row(LocalDate.of(2026, 12, 5), "SALARIO EMPRESA", new BigDecimal("3500.00")));
    }

    @Test
    void ofxXmlWithClosingTags() {
        String ofx = """
                <?xml version="1.0"?><OFX><BANKTRANLIST>
                <STMTTRN><TRNTYPE>DEBIT</TRNTYPE><DTPOSTED>20261201</DTPOSTED><TRNAMT>-10,50</TRNAMT><MEMO>Padaria</MEMO></STMTTRN>
                </BANKTRANLIST></OFX>""";
        assertThat(parse(ofx).rows()).containsExactly(
                new StatementParser.Row(LocalDate.of(2026, 12, 1), "Padaria", new BigDecimal("-10.50")));
    }

    @Test
    void nubankAccountCsv() {
        String csv = """
                Data,Valor,Identificador,Descrição
                01/12/2026,-32.5,abc,Compra no débito - Uber
                02/12/2026,1500.00,def,"Transferência recebida - Fulano, Silva"
                """;
        var result = parse(csv);
        assertThat(result.format()).isEqualTo(StatementParser.Format.CSV);
        assertThat(result.rows()).containsExactly(
                new StatementParser.Row(LocalDate.of(2026, 12, 1), "Compra no débito - Uber", new BigDecimal("-32.5")),
                new StatementParser.Row(LocalDate.of(2026, 12, 2), "Transferência recebida - Fulano, Silva",
                        new BigDecimal("1500.00")));
    }

    @Test
    void nubankCardCsvInvertsSign() {
        String csv = """
                date,title,amount
                2026-12-04,Netflix,55.90
                2026-12-06,Pagamento recebido,-300.00
                """;
        assertThat(parse(csv).rows()).extracting(StatementParser.Row::amount)
                .containsExactly(new BigDecimal("-55.90"), new BigDecimal("300.00"));
    }

    @Test
    void brazilianSemicolonCsvWithPreambleAndBalanceLines() {
        String csv = """
                Extrato Conta Corrente
                Período: 01/12/2026 a 31/12/2026

                Data Lançamento;Histórico;Descrição;Valor;Saldo
                03/12/2026;Pix enviado;Mercado Bom Preço;-1.234,56;10.000,00
                04/12/2026;Pix recebido;João;R$ 250,00;10.250,00
                ;SALDO DO DIA;;;10.250,00
                """;
        var result = parse(csv);
        assertThat(result.rows()).extracting(StatementParser.Row::amount)
                .containsExactly(new BigDecimal("-1234.56"), new BigDecimal("250.00"));
        assertThat(result.rows().getFirst().description()).isEqualTo("Pix enviado - Mercado Bom Preço");
        assertThat(result.skipped()).isEqualTo(1);
    }

    @Test
    void creditAndDebitColumns() {
        String csv = """
                Data;Descrição;Crédito;Débito
                05/12/26;Aluguel;;1.800,00
                06/12/26;Rendimento;12,34;
                """;
        assertThat(parse(csv).rows()).extracting(StatementParser.Row::amount)
                .containsExactly(new BigDecimal("-1800.00"), new BigDecimal("12.34"));
    }

    @Test
    void amountFormats() {
        assertThat(StatementParser.parseAmount("1.234,56")).isEqualByComparingTo("1234.56");
        assertThat(StatementParser.parseAmount("-1,234.56")).isEqualByComparingTo("-1234.56");
        assertThat(StatementParser.parseAmount("(12,30)")).isEqualByComparingTo("-12.30");
        assertThat(StatementParser.parseAmount("12,30 D")).isEqualByComparingTo("-12.30");
        assertThat(StatementParser.parseAmount("12,30-")).isEqualByComparingTo("-12.30");
        assertThat(StatementParser.parseAmount("0.5")).isEqualByComparingTo("0.5");
    }

    @Test
    void rejectsUnknownFiles() {
        assertThatThrownBy(() -> parse("nome,idade\nAna,30\n")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> parse("   ")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> parse("%PDF-1.7\n...")).isInstanceOf(BusinessException.class)
                .hasMessageContaining("PDF");
    }
}
