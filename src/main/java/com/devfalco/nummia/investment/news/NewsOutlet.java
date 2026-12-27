package com.devfalco.nummia.investment.news;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Veículos aceitos. O índice traz qualquer site, inclusive propaganda disfarçada de notícia;
 * num app de finanças, só entra veículo conhecido. Para incluir outro, basta uma linha.
 */
final class NewsOutlet {

    /** Domínio e nome. O subdomínio mais específico vem antes do domínio principal. */
    private static final Map<String, String> OUTLETS = new LinkedHashMap<>();

    static {
        OUTLETS.put("infomoney.com.br", "InfoMoney");
        OUTLETS.put("valorinveste.globo.com", "Valor Investe");
        OUTLETS.put("valor.globo.com", "Valor Econômico");
        OUTLETS.put("oglobo.globo.com", "O Globo");
        OUTLETS.put("g1.globo.com", "g1");
        OUTLETS.put("einvestidor.estadao.com.br", "E-Investidor");
        OUTLETS.put("estadao.com.br", "Estadão");
        OUTLETS.put("folha.uol.com.br", "Folha de S.Paulo");
        OUTLETS.put("economia.uol.com.br", "UOL Economia");
        OUTLETS.put("moneytimes.com.br", "Money Times");
        OUTLETS.put("seudinheiro.com", "Seu Dinheiro");
        OUTLETS.put("exame.com", "Exame");
        OUTLETS.put("cnnbrasil.com.br", "CNN Brasil");
        OUTLETS.put("investnews.com.br", "InvestNews");
        OUTLETS.put("suno.com.br", "Suno");
        OUTLETS.put("fiis.com.br", "FIIs.com.br");
        OUTLETS.put("borainvestir.b3.com.br", "Bora Investir (B3)");
        OUTLETS.put("agenciabrasil.ebc.com.br", "Agência Brasil");
        OUTLETS.put("neofeed.com.br", "NeoFeed");
        OUTLETS.put("braziljournal.com", "Brazil Journal");
        OUTLETS.put("bpmoney.com.br", "BP Money");
        OUTLETS.put("spacemoney.com.br", "SpaceMoney");
        OUTLETS.put("istoedinheiro.com.br", "IstoÉ Dinheiro");
        OUTLETS.put("forbes.com.br", "Forbes Brasil");
        OUTLETS.put("br.investing.com", "Investing.com");
        OUTLETS.put("poder360.com.br", "Poder360");
        OUTLETS.put("correiobraziliense.com.br", "Correio Braziliense");
        OUTLETS.put("gazetadopovo.com.br", "Gazeta do Povo");
        OUTLETS.put("band.com.br", "Band");
    }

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
