package com.devfalco.nummia.investment.fundamentals;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AssetFundamentalsRepository extends JpaRepository<AssetFundamentals, UUID> {

    Optional<AssetFundamentals> findByTicker(String ticker);

    List<AssetFundamentals> findByTickerIn(Collection<String> tickers);

    List<AssetFundamentals> findByKind(AssetFundamentals.Kind kind);

    @Query("select max(f.checkedAt) from AssetFundamentals f where f.kind = :kind")
    Instant lastCheck(AssetFundamentals.Kind kind);

    /** Última busca que já trouxe o campo: serve para refazê-la quando a tela ganha dados novos. */
    @Query("select max(f.checkedAt) from AssetFundamentals f where f.kind = :kind and f.data like concat('%\"', :field, '\"%')")
    Instant lastCheckWith(AssetFundamentals.Kind kind, String field);
}
