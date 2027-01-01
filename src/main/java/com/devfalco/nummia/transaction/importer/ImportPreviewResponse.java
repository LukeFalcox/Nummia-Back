package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.transaction.TransactionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Lançamentos lidos do extrato, para o usuário revisar antes de importar. Nada é gravado.
 *
 * @param skipped linhas que não pareciam lançamentos (saldos, totais, cabeçalhos)
 */
public record ImportPreviewResponse(String format, List<Item> items, int skipped) {

    /**
     * @param amount     valor positivo
     * @param categoryId categoria sugerida
     * @param duplicate  já existe na conta: mesma data, tipo e valor, ou uma recorrente ou conta paga de
     *                   mesmo valor e descrição parecida em dias próximos
     * @param existing   a movimentação parecida de outro dia. Com {@code duplicate} falso, só o valor e os
     *                   dias próximos batem: a pessoa decide se é a mesma
     * @param transfer   é pagamento de fatura: dinheiro que muda de conta, não receita nem despesa
     * @param transferAccountId a outra conta da transferência, quando dá para saber
     * @param investmentName    aplicação ou resgate: investimento da aba Investimentos que o
     *                          lançamento atualiza (ex.: "RDB Nubank"); nulo nos demais
     * @param ownMoney   dinheiro da própria pessoa que só mudou de lugar (aplicação, resgate,
     *                   transferência para si): não conta como receita nem despesa
     */
    public record Item(LocalDate date, String description, BigDecimal amount, TransactionType type,
                       UUID categoryId, boolean duplicate, boolean transfer, UUID transferAccountId,
                       String investmentName, boolean ownMoney, Existing existing) {
    }

    public record Existing(LocalDate date, String description) {
    }
}
