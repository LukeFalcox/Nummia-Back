package com.devfalco.nummia.investment.news;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Manchete com link para o veículo. É a mesma para todo mundo. */
@Entity
@Table(name = "investment_news")
@Getter
@Setter
@NoArgsConstructor
public class InvestmentNews extends BaseEntity {

    static final int MAX_URL = 1000;
    static final int MAX_TITLE = 300;

    @Column(nullable = false, length = MAX_URL)
    private String url;

    @Column(nullable = false, length = MAX_TITLE)
    private String title;

    @Column(nullable = false, length = 80)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NewsTopic topic;

    /** Quando o índice encontrou a matéria, em geral minutos depois da publicação. */
    @Column(name = "published_at", nullable = false)
    private Instant publishedAt;
}
