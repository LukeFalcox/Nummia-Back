package com.devfalco.nummia.investment.news;

import java.time.Instant;
import java.util.UUID;

public record InvestmentNewsResponse(UUID id, String title, String source, String url, NewsTopic topic,
                                     Instant publishedAt) {

    static InvestmentNewsResponse from(InvestmentNews n) {
        return new InvestmentNewsResponse(n.getId(), n.getTitle(), n.getSource(), n.getUrl(), n.getTopic(),
                n.getPublishedAt());
    }
}
