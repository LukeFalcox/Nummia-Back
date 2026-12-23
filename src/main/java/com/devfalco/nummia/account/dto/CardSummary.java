package com.devfalco.nummia.account.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Situação do cartão hoje. Os pagamentos quitam primeiro as faturas já fechadas.
 *
 * @param openInvoice    fatura que ainda está recebendo compras, menos o que já foi pago adiantado
 * @param openDueDate    vencimento da fatura aberta
 * @param closedInvoice  o que falta pagar das faturas já fechadas
 * @param closedDueDate  vencimento da última fatura fechada
 * @param committed      tudo o que ocupa o limite: faturas em aberto e parcelas futuras
 * @param availableLimit limite livre; nulo se o cartão não tem limite cadastrado
 */
public record CardSummary(
        BigDecimal openInvoice,
        LocalDate openDueDate,
        BigDecimal closedInvoice,
        LocalDate closedDueDate,
        BigDecimal committed,
        BigDecimal availableLimit
) {
}
