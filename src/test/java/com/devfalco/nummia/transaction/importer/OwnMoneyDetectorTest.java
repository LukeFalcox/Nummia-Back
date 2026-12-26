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
    void transfersWithTheWholeNameAreOwnMoney() {
        assertThat(ana.detect("Transferência enviada pelo Pix - ANA MARIA DE SOUZA - XP INVESTIMENTOS CCTVM S.A.", true))
                .isEqualTo(Reason.OWN_TRANSFER);
        assertThat(ana.detect("Transferência Recebida - Ana Maria de Souza - Banco X", false))
                .isEqualTo(Reason.OWN_TRANSFER);
    }

    @Test
    void otherPeopleAndPurchasesStayAsTheyAre() {
        assertThat(ana.detect("Transferência enviada pelo Pix - Ana Lima - XP INVESTIMENTOS CCTVM", true)).isNull();
        assertThat(ana.detect("Transferência enviada pelo Pix - Mariana Souza - Banco X", true)).isNull();
        assertThat(ana.detect("Compra no débito - Ana de Souza Doces", true)).isNull();
        assertThat(ana.detect("Pix enviado - Mercado Central", true)).isNull();
    }

    @Test
    void aSingleNameNeedsABroker() {
        var souza = new OwnMoneyDetector("Souza");
        assertThat(souza.detect("Pix enviado - Ana de Souza - XP INVESTIMENTOS CCTVM", true)).isEqualTo(Reason.OWN_TRANSFER);
        assertThat(souza.detect("Pix enviado - Ana de Souza - Banco X", true)).isNull();
        assertThat(new OwnMoneyDetector(null).detect("Pix enviado - XP INVESTIMENTOS", true)).isNull();
    }
}
