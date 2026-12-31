package com.devfalco.nummia.transaction.importer;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BankFeedEntryRepository extends JpaRepository<BankFeedEntry, UUID> {

    List<BankFeedEntry> findByFeedId(UUID feedId);

    /** Movimentações que outra conta conectada também usa (o pagamento da fatura está nos dois lados). */
    @Query("""
            select e from BankFeedEntry e
            where e.feedId <> :feedId and e.transactionId in :transactionIds""")
    List<BankFeedEntry> usedByOthers(UUID feedId, Collection<UUID> transactionIds);
}
