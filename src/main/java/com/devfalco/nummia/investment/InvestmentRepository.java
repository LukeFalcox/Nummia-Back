package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InvestmentRepository extends JpaRepository<Investment, UUID> {

    List<Investment> findByUserIdOrderByBalanceDesc(UUID userId);

    /** Código e nome do que é negociado em bolsa, somando todo mundo, sem dizer de quem é. */
    @Query("select distinct concat(coalesce(i.code, ''), ' ', i.name) from Investment i"
            + " where i.type in (InvestmentType.EQUITY, InvestmentType.ETF, InvestmentType.MUTUAL_FUND)")
    List<String> findTradedNames();

    List<Investment> findByConnectionId(UUID connectionId);

    Optional<Investment> findByIdAndUserId(UUID id, UUID userId);

    Optional<Investment> findFirstByUserIdAndSourceAndNameIgnoreCase(UUID userId, InvestmentSource source, String name);

    List<Investment> findByUserIdAndSource(UUID userId, InvestmentSource source);

    /** Criptomoedas lançadas com código e quantidade, de todo mundo: o saldo acompanha a cotação. */
    @Query("select i from Investment i where i.source = InvestmentSource.MANUAL and i.type = InvestmentType.CRYPTO"
            + " and i.code is not null and i.quantity is not null")
    List<Investment> findQuotedCrypto();

    /** Só o saldo, e só se a quantidade ainda é a mesma: não desfaz uma edição feita no meio do caminho. */
    @Modifying
    @Transactional
    @Query("update Investment i set i.balance = :balance, i.updatedAt = instant"
            + " where i.id = :id and i.quantity = :quantity")
    void updateBalance(UUID id, BigDecimal quantity, BigDecimal balance);

    void deleteByUserIdAndSource(UUID userId, InvestmentSource source);
}
