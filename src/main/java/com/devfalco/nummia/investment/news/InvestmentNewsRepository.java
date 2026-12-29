package com.devfalco.nummia.investment.news;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface InvestmentNewsRepository extends JpaRepository<InvestmentNews, UUID> {

    @Query("select n from InvestmentNews n where :topic is null or n.topic = :topic order by n.publishedAt desc, n.id")
    Page<InvestmentNews> findLatest(NewsTopic topic, Pageable pageable);

    @Query("select n from InvestmentNews n where :topic is null or n.topic = :topic order by n.publishedAt desc, n.id")
    List<InvestmentNews> findAllLatest(NewsTopic topic);

    List<InvestmentNews> findByPublishedAtAfterOrderByPublishedAtDesc(Instant after);

    boolean existsByUrlOrTitle(String url, String title);

    @Modifying
    @Query("delete from InvestmentNews n where n.publishedAt < :before")
    int deleteOlderThan(Instant before);
}
