package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.transaction.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Lançamentos revisados pelo usuário, para gravar de uma vez na conta. */
public record ImportRequest(
        @NotNull UUID accountId,
        @NotEmpty @Size(max = StatementParser.MAX_ROWS) List<@Valid Item> items,
        /** De quem são os lançamentos: id ou SHARED. Ausente: de quem é a conta; se for da casa, quem importa. */
        String person
) {
    public record Item(
            @NotNull LocalDate date,
            @NotBlank @Size(max = 160) String description,
            @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal amount,
            @NotNull TransactionType type,
            /** Obrigatória, exceto em transferências. */
            UUID categoryId,
            /**
             * Se informada, o lançamento vira uma transferência com essa conta: tipo INCOME = o dinheiro
             * veio dela, EXPENSE = foi para ela.
             */
            UUID transferAccountId,
            /**
             * Aplicação (EXPENSE) ou resgate (INCOME): soma ou tira o valor do investimento com
             * este nome na aba Investimentos, criando-o se preciso.
             */
            @Size(max = 200) String investmentName,
            /**
             * Com investmentName: só atualiza o investimento, sem criar o lançamento na conta (a
             * aplicação já foi importada antes, por exemplo).
             */
            Boolean investmentOnly,
            /** Só mudou de lugar: não conta como receita nem despesa. Ausente: vale para aplicações e resgates. */
            Boolean ownMoney
    ) {
        /** O que gravar no lançamento; nulo = não se sabe. */
        Boolean ownMoneyOrDefault() {
            if (ownMoney != null) return ownMoney;
            return investmentName != null && !investmentName.isBlank() ? Boolean.TRUE : null;
        }

        public boolean onlyInvestment() {
            return Boolean.TRUE.equals(investmentOnly) && investmentName != null && !investmentName.isBlank()
                    && transferAccountId == null;
        }
    }
}
