package com.devfalco.nummia.investment.news;

/**
 * Canais de investimento do YouTube, conferidos um a um (há cópias com nome parecido). O id não muda.
 * Canal que publica sobretudo política e noticiário geral, como o do InfoMoney, fica de fora: tomaria a lista.
 */
public enum VideoChannel {
    INVESTIDOR_SARDINHA("Investidor Sardinha", "UCM3vJxmuJJkk1r0yzFI9eZg"),
    GERACAO_DIVIDENDOS("Geração Dividendos", "UCzLAzI6Q-0WX2IbKfLmtZUw"),
    PROFESSOR_BARONI("Professor Baroni", "UCSXdP8V4jRaw-8YMTpa6glw"),
    SUNO("Suno", "UCWDeEIDAIi_oYKDiqwfGyRg"),
    PRIMO_RICO("O Primo Rico", "UCT4nDeU5pv1XIGySbSK-GgA"),
    BRUNO_PERINI("Bruno Perini", "UCCE-jo1GvBJqyj1b287h7jA");

    private final String label;
    private final String channelId;

    VideoChannel(String label, String channelId) {
        this.label = label;
        this.channelId = channelId;
    }

    public String label() {
        return label;
    }

    /** Lista de envios do canal: o mesmo id, com UU no lugar de UC. */
    String uploadsPlaylist() {
        return "UU" + channelId.substring(2);
    }
}
