package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.transaction.importer.OwnMoneyDetector.Reason;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OwnMoneyDetectorTest {

    private final OwnMoneyDetector ana = new OwnMoneyDetector("Ana de Souza");

    @Test
    void investmentsAreOwnMoneyInBothDirections() {
        assertThat(ana.detect("Aplicação RDB", true)).isEqualTo(Reason.INVESTMENT);
        assertThat(ana.detect("Resgate RDB", false)).isEqualTo(Reason.INVESTMENT);
        assertThat(ana.detect("Rendimento RDB", false)).isNull();
    }

    @Test
    void cryptoIsAnInvestment() {
        assertThat(ana.detect("Compra de criptomoedas", true)).isEqualTo(Reason.INVESTMENT);
        assertThat(ana.detect("Venda de criptomoedas", false)).isEqualTo(Reason.INVESTMENT);
        assertThat(ana.detect("Compra no débito - Cripto Café", true)).isNull();
        assertThat(ana.detect("Reembolso - Compra de criptomoedas", false)).isNull();
    }

    @Test
    void cardCreditAddedToTheAccountIsNotIncome() {
        String added = "Valor adicionado na conta por cartão de crédito - Valor adicionado para Pix no Crédito";
        assertThat(ana.detect(added, false)).isEqualTo(Reason.CARD_CREDIT);
        assertThat(ana.detect(added, true)).isNull();
        assertThat(ana.detect("Pagamento de fatura do cartão de crédito", true)).isNull();
        assertThat(ana.detect("Estorno cartão de crédito", false)).isNull();
    }

    @Test
    void transfersWithTheWholeNameAreOwnMoney() {
        assertThat(ana.detect("Transferência enviada pelo Pix - ANA MARIA DE SOUZA - •••.123.456-•• - Banco X", true))
                .isEqualTo(Reason.OWN_TRANSFER);
        assertThat(ana.detect("Transferência Recebida - Ana Maria de Souza - Banco X", false))
                .isEqualTo(Reason.OWN_TRANSFER);
    }

    @Test
    void otherPeopleAndPurchasesStayAsTheyAre() {
        assertThat(ana.detect("Transferência enviada pelo Pix - Ana Lima - Banco X", true)).isNull();
        assertThat(ana.detect("Transferência enviada pelo Pix - Mariana Souza - Banco X", true)).isNull();
        assertThat(ana.detect("Compra no débito - Ana de Souza Doces", true)).isNull();
        assertThat(ana.detect("Pix enviado - Mercado Central", true)).isNull();
    }

    @Test
    void transfersToABrokerDoNotDependOnTheRegisteredName() {
        String broker = "Transferência enviada - Ana Souza - •••.123.456-•• - XP Investimentos Corretora de Câmbio "
                + "Títulos e Valores Mobiliários S.A. (0102)";
        assertThat(new OwnMoneyDetector("admin").detect(broker, true)).isEqualTo(Reason.OWN_TRANSFER);
        assertThat(new OwnMoneyDetector(null).detect(broker, true)).isEqualTo(Reason.OWN_TRANSFER);
        assertThat(new OwnMoneyDetector("Souza").detect("Pix enviado - Ana de Souza - Banco X", true)).isNull();
    }

    @Test
    void moneyFromTheOwnCompanyIsStillIncome() {
        assertThat(ana.detect("Transferência Recebida - 12.345.678 ANA DE SOUZA - 12.345.678/0001-90 - Banco X", false))
                .isNull();
        assertThat(ana.detect("Pix enviado - Corretora de Seguros X - 12.345.678/0001-90 - Banco X", true)).isNull();
    }
}
