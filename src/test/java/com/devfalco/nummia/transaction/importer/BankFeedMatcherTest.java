package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.investment.pluggy.PluggyClient;
import com.devfalco.nummia.transaction.Transaction;
import com.devfalco.nummia.transaction.TransactionType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Regras do extrato automático que não dependem do banco de dados. Todos os dados são fictícios. */
class BankFeedMatcherTest {

    private static final LocalDate D = LocalDate.of(2026, 5, 10);
    private final FinancialAccount account = account();

    @Test
    void exactPairWinsOverNearbyDays() {
        Transaction ninth = tx(TransactionType.EXPENSE, "5.40", D.minusDays(1), "Metro Linha 1");
        Transaction tenth = tx(TransactionType.EXPENSE, "5.40", D, "Metro Linha 1");
        // O do dia 11 não existe no Nummia; o do dia 10 não pode perder o par exato para ele.
        var found = matcher(ninth, tenth).match(List.of(row("a", D.plusDays(1), "-5.40", "Metro Linha 1"),
                row("b", D, "-5.40", "Metro Linha 1"), row("c", D.minusDays(1), "-5.40", "Metro Linha 1")), Set.of());
        assertThat(found).containsOnlyKeys("b", "c");
        assertThat(found.get("b")).isSameAs(tenth);
        assertThat(found.get("c")).isSameAs(ninth);
    }

    @Test
    void nearbyDayNeedsSimilarDescription() {
        assertThat(matcher(tx(TransactionType.EXPENSE, "20", D, "Transferência enviada pelo Pix - PADARIA SOL LTDA - 11.222.333/0001-44"))
                .match(List.of(row("a", D.plusDays(1), "-20", "Transferência enviada pelo Pix - PADARIA SOL LTDA")), Set.of()))
                .hasSize(1);
        assertThat(matcher(tx(TransactionType.EXPENSE, "20", D, "Transferência enviada pelo Pix - PADARIA SOL LTDA"))
                .match(List.of(row("a", D.plusDays(1), "-20", "Transferência enviada pelo Pix - MERCADO LUA")), Set.of()))
                .isEmpty();
        // Sentido contrário nunca casa.
        assertThat(matcher(tx(TransactionType.INCOME, "20", D, "PADARIA SOL"))
                .match(List.of(row("a", D, "-20", "PADARIA SOL")), Set.of())).isEmpty();
    }

    @Test
    void eachTransactionServesOneRowOnly() {
        var found = matcher(tx(TransactionType.EXPENSE, "8", D, "Café"))
                .match(List.of(row("a", D, "-8", "Café"), row("b", D, "-8", "Café")), Set.of());
        assertThat(found).hasSize(1);
    }

    @Test
    void readsPluggyDatesAndAmounts() {
        assertThat(BankFeedRow.parseDate("2026-05-10T03:00:00.000Z")).isEqualTo(D);
        assertThat(BankFeedRow.parseDate("2026-05-11T01:30:00.000Z")).isEqualTo(D);
        assertThat(BankFeedRow.parseDate("2026-05-10T00:00:00.000Z")).isEqualTo(D);
        assertThat(BankFeedRow.parseDate("x")).isNull();

        // No cartão a compra vem positiva: o sentido é o do tipo. Em dólar, vale o valor convertido.
        BankFeedRow usd = BankFeedRow.from(new PluggyClient.Transaction("1", "Assinatura &amp; Cia", new BigDecimal("20"),
                new BigDecimal("114.40"), "USD", "2026-05-10T03:00:00.000Z", "DEBIT", "PENDING", "09000000", null), "BRL");
        assertThat(usd.amount()).isEqualByComparingTo("-114.40");
        assertThat(usd.description()).isEqualTo("Assinatura & Cia");
        assertThat(usd.pending()).isTrue();
        assertThat(usd.categoryHint()).isEqualTo("Assinaturas");
        assertThat(BankFeedRow.from(new PluggyClient.Transaction("1", "Sem conversão", new BigDecimal("20"), null, "USD",
                "2026-05-10", "DEBIT", "POSTED", null, null), "BRL")).isNull();

        BankFeedRow pix = BankFeedRow.from(new PluggyClient.Transaction("2", "Compra no débito|PADARIA SOL", new BigDecimal("-8"),
                null, "BRL", "2026-05-10", "DEBIT", "POSTED", null, null), "BRL");
        assertThat(pix.description()).isEqualTo("Compra no débito - PADARIA SOL");
        assertThat(pix.merchant()).isEqualTo("PADARIA SOL");
    }

    @Test
    void sameCpfOnBothSidesIsTheSamePerson() {
        assertThat(BankFeedRow.from(transfer("CPF", "111.222.333-44", "11122233344"), "BRL").samePerson()).isTrue();
        assertThat(BankFeedRow.from(transfer("CPF", "111.222.333-44", "555.222.333-44"), "BRL").samePerson()).isFalse();
        assertThat(BankFeedRow.from(transfer("CNPJ", "11.222.333/0001-44", "11.222.333/0001-44"), "BRL").samePerson()).isFalse();
    }

    @Test
    void microCompanyWithThePersonsNameIsNotAnOwnTransfer() {
        OwnMoneyDetector own = new OwnMoneyDetector("Ana Souza Lima");
        assertThat(own.detect("Transferência Recebida - 12.345.678 ANA SOUZA LIMA", false)).isNull();
        assertThat(own.detect("Transferência Recebida - Ana Souza Lima", false)).isEqualTo(OwnMoneyDetector.Reason.OWN_TRANSFER);
        // CPF parcialmente escondido, como no extrato em arquivo, não é CNPJ.
        assertThat(own.detect("Transferência enviada pelo Pix - Ana Souza Lima - •••.123.456-•• - BANCO X", true))
                .isEqualTo(OwnMoneyDetector.Reason.OWN_TRANSFER);
        assertThat(own.detect("Transferência enviada pelo Pix - Ana Souza Lima - 111.222.333-44", true))
                .isEqualTo(OwnMoneyDetector.Reason.OWN_TRANSFER);
    }

    @Test
    void brokerTradesAreOwnMoneyAndDividendsAreIncome() {
        OwnMoneyDetector own = new OwnMoneyDetector("Ana Souza Lima");
        assertThat(own.detect("OPERAÇÕES EM BOLSA PR 23/12/2026 NOTA Nº 123", true)).isEqualTo(OwnMoneyDetector.Reason.INVESTMENT);
        assertThat(own.detect("COMPRA TESOURO DIRETO CLIENTES", true)).isEqualTo(OwnMoneyDetector.Reason.INVESTMENT);
        assertThat(own.detect("PAGAMENTO DE RESGATE DE RENDA VARIÁVEL ABCD", false)).isEqualTo(OwnMoneyDetector.Reason.INVESTMENT);
        assertThat(own.detect("RENDIMENTOS DE CLIENTES ABCD11 S/ 10", false)).isNull();
        assertThat(own.detect("JUROS S/ CAPITAL DE CLIENTES ABCD4 S/ 10", false)).isNull();
    }

    private static PluggyClient.Transaction transfer(String type, String payer, String receiver) {
        return new PluggyClient.Transaction("1", "Transferência", BigDecimal.TEN, null, "BRL", "2026-05-10", "DEBIT",
                "POSTED", null, new PluggyClient.PaymentData(
                new PluggyClient.Party(null, new PluggyClient.Document(type, payer)),
                new PluggyClient.Party(null, new PluggyClient.Document(type, receiver))));
    }

    private BankFeedMatcher matcher(Transaction... existing) {
        return new BankFeedMatcher(account.getId(), List.of(existing));
    }

    private static BankFeedRow row(String id, LocalDate date, String amount, String description) {
        return new BankFeedRow(id, date, description, description, new BigDecimal(amount), false, null, false);
    }

    private Transaction tx(TransactionType type, String amount, LocalDate date, String description) {
        Transaction t = new Transaction();
        t.setId(UUID.randomUUID());
        t.setAccount(account);
        t.setType(type);
        t.setAmount(new BigDecimal(amount));
        t.setDate(date);
        t.setDescription(description);
        return t;
    }

    private static FinancialAccount account() {
        FinancialAccount a = new FinancialAccount();
        a.setId(UUID.randomUUID());
        return a;
    }

    @Test
    void paidBillMatchesEvenWithAnotherNameAtTheBank() {
        Transaction rent = tx(TransactionType.EXPENSE, "1500", D, "Aluguel");
        var rows = List.of(row("a", D.plusDays(2), "-1500", "Pix enviado - Fulano de Tal"));
        assertThat(matcher(rent).match(rows, Set.of())).isEmpty();
        assertThat(new BankFeedMatcher(account.getId(), List.of(rent), Set.of(rent.getId())).match(rows, Set.of()))
                .hasSize(1);
    }
}
