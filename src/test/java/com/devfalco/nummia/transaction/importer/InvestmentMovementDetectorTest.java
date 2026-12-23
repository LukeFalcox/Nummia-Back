package com.devfalco.nummia.transaction.importer;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InvestmentMovementDetectorTest {

    private static String product(String description, boolean outgoing) {
        var p = InvestmentMovementDetector.product(description, outgoing);
        return p == null ? null : p.name();
    }

    @Test
    void recognizesApplicationsAndWithdrawals() {
        assertThat(product("Aplicação RDB", true)).isEqualTo("RDB");
        assertThat(product("Resgate RDB", false)).isEqualTo("RDB");
        assertThat(product("APLICACAO CDB DI", true)).isEqualTo("CDB");
        assertThat(product("Dinheiro guardado", true)).isEqualTo("Caixinha");
        assertThat(product("Resgate Tesouro Selic", false)).isEqualTo("Tesouro Direto");
        assertThat(product("Aplicação automática", true)).isEqualTo("Aplicação");
    }

    @Test
    void ignoresEverythingElse() {
        // direção errada: aplicação que "entra" não é aplicação
        assertThat(product("Aplicação RDB", false)).isNull();
        assertThat(product("Transferência enviada pelo Pix - Invest Corretora", true)).isNull();
        assertThat(product("Rendimento RDB", false)).isNull();
        assertThat(product("Compra no débito - Mercado", true)).isNull();
        assertThat(product("Uber *Trip", true)).isNull();
    }
}
