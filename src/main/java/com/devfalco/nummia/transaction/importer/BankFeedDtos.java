package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Entradas e saídas da API do extrato automático. */
public final class BankFeedDtos {

    private BankFeedDtos() {
    }

    /**
     * @param balance    saldo informado pelo banco; no cartão, o limite usado
     * @param accountId  conta do Nummia que recebe os lançamentos; nulo = desligado
     * @param suggestion o que a tela já deixa escolhido, só enquanto está desligado
     * @param duplicate  só quando está ligado numa conta e o extrato já existia em outra
     */
    public record FeedResponse(UUID id, UUID connectionId, String institution, String name, String number,
                               BankFeed.Kind kind, BigDecimal balance, UUID accountId, String accountName,
                               LocalDate startDate, Instant lastSyncedAt, Suggestion suggestion,
                               Duplicate duplicate) {
    }

    /** Outra conta do Nummia com os mesmos lançamentos: tudo está contando em dobro. */
    public record Duplicate(UUID accountId, String accountName) {
    }

    /**
     * @param enable    vale a pena ligar (falso para uma segunda conta zerada de mesmo número)
     * @param accountId conta do Nummia que parece ser a mesma; nulo = criar uma
     * @param newName   nome da conta a criar
     */
    public record Suggestion(boolean enable, UUID accountId, String newName, AccountType newType, LocalDate startDate) {
    }

    public record ActivateRequest(@NotEmpty @Size(max = 50) List<@Valid @NotNull Choice> feeds) {
        /**
         * @param accountId conta que recebe os lançamentos; nulo = cria uma
         * @param startDate primeiro dia a trazer; nulo = o sugerido
         */
        public record Choice(@NotNull UUID feedId, UUID accountId, LocalDate startDate) {
        }
    }

    /**
     * @param created   lançamentos novos
     * @param matched   lançamentos que já estavam no Nummia e não foram repetidos
     * @param converted pagamentos de fatura já lançados como despesa que viraram transferência
     */
    public record SyncResult(int created, int matched, int converted) {
        static final SyncResult NONE = new SyncResult(0, 0, 0);

        SyncResult plus(SyncResult o) {
            return new SyncResult(created + o.created, matched + o.matched, converted + o.converted);
        }
    }
}
