package com.devfalco.nummia.investment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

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

    void deleteByUserIdAndSource(UUID userId, InvestmentSource source);
}
