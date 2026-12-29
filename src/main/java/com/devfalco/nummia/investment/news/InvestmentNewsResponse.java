package com.devfalco.nummia.investment.news;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** @param cited o que a manchete cita da carteira da pessoa */
public record InvestmentNewsResponse(UUID id, String title, String source, String url, NewsTopic topic,
                                     Instant publishedAt, List<String> cited) {

    static InvestmentNewsResponse from(InvestmentNews n, Holdings holdings) {
        return new InvestmentNewsResponse(n.getId(), n.getTitle(), n.getSource(), n.getUrl(), n.getTopic(),
                n.getPublishedAt(), holdings.citedIn(n.getTitle()));
    }
}
