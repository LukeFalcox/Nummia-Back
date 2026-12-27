package com.devfalco.nummia.investment.news;

import java.net.URI;
import java.util.Map;
import java.util.Optional;

/** Veículos aceitos, pelo domínio do link. Feed novo de outro veículo precisa de uma linha aqui. */
final class NewsOutlet {

    private static final Map<String, String> OUTLETS = Map.of(
            "infomoney.com.br", "InfoMoney",
            "agenciabrasil.ebc.com.br", "Agência Brasil");

    private NewsOutlet() {
    }

    /** Nome do veículo dono do endereço; vazio se não for um dos aceitos ou se o link não for http(s). */
    static Optional<String> nameOf(String url) {
        try {
            URI uri = URI.create(url);
            String host = uri.getHost();
            if (host == null || uri.getUserInfo() != null
                    || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))) {
                return Optional.empty();
            }
            return OUTLETS.entrySet().stream()
                    .filter(e -> host.equals(e.getKey()) || host.endsWith("." + e.getKey()))
                    .map(Map.Entry::getValue).findFirst();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
