package com.devfalco.nummia.assistant.ai;

import com.devfalco.nummia.investment.AssetClass;
import com.devfalco.nummia.investment.dto.InvestmentAllocation;
import com.devfalco.nummia.investment.dto.InvestmentAllocation.Share;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.devfalco.nummia.assistant.ai.LocalAiClient.brl;
import static com.devfalco.nummia.assistant.ai.LocalAiClient.pct;

/**
 * Parte do assistente que fala de investimentos: explica os assuntos, mostra como a carteira está e
 * calcula um aporte.
 *
 * <p>Não recomenda ativo nem divisão: indicar isso para uma pessoa, mesmo só a classe, é consultoria e
 * exige registro na CVM (Resolução CVM 19, art. 1º). O aporte é só a conta para chegar à divisão que a
 * própria pessoa escolheu.
 */
final class InvestmentGuide {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal CONCENTRATED_CLASS = BigDecimal.valueOf(60);
    private static final BigDecimal CONCENTRATED_ASSET = BigDecimal.valueOf(25);

    static final String ASK_PORTFOLIO = "Como estão meus investimentos?";
    private static final String ASK_TARGET = "Quero escolher minha divisão";
    private static final String ASK_CONTRIBUTION = "Onde coloco um aporte de R$ 500?";

    private static final Pattern EXPLAIN = Pattern.compile(
            "\\bexpli\\w+|como (que )?funciona|\\bo que (e|sao)\\b|\\bdiferenca\\b|\\bsignifica\\b");
    /** Perguntas de gastos, orçamento e metas continuam com as outras respostas. */
    private static final Pattern OTHER_SUBJECT = Pattern.compile(
            "\\bgast\\w*|\\bdespesas?\\b|\\bpaguei\\b|\\borcamentos?\\b|\\bmetas?\\b|\\beconomiz\\w*");
    private static final Pattern PORTFOLIO = Pattern.compile(
            "\\b(meus?|minhas?|tenho|estou)\\b.{0,25}\\b(investiment\\w*|investid\\w*|carteira|fiis?|fundos|acoes|tesouro|renda (fixa|variavel)|cdbs?)\\b"
                    + "|\\bcomo (esta|estao|vai|vao)\\b.*\\b(investimentos?|carteira)\\b|\\bcarteira de investimentos?\\b");
    /** "Carteira" também é o nome comum da conta de dinheiro vivo. */
    private static final Pattern CASH_WALLET = Pattern.compile("\\b(saldo|quanto tenho|conta)\\b");
    private static final Pattern CONTRIBUTION = Pattern.compile("\\baport\\w*");
    private static final Pattern INVEST_VERB = Pattern.compile("\\b(invest(ir|o|isse)|aplic(ar|o))\\b");
    private static final Pattern PUT_VERB = Pattern.compile("\\b(coloc(ar|o)|dividir|divido)\\b");
    private static final Pattern INCOME = Pattern.compile("\\b(ganho|recebo|salario)\\b");
    private static final Pattern DIVISION = Pattern.compile(
            "\\bdivisao\\b|\\balocacao\\b|\\bcarteira (ideal|recomendada)\\b");
    /** "Divisão das contas da casa" é da conta família. */
    private static final Pattern SHARED_BILLS = Pattern.compile("\\b(casa|contas?|familia)\\b");
    private static final Pattern PICK = Pattern.compile(
            "\\bmelhor(es)?\\b|\\bindic\\w+|\\brecomend\\w+|\\bvale a pena\\b|\\bdevo\\b|\\b(qual|quais|que)\\b.{0,30}\\b(compr|vend)\\w+");
    private static final Pattern INVESTING = Pattern.compile("\\binvest(ir|imentos?)\\b");

    private static final Pattern EASY = Pattern.compile(
            "\\bfacil\\b|\\bsimples\\b|\\biniciante\\b|\\bleig[oa]\\b|\\bcomecando\\b|\\bcomecei agora\\b|\\bnao entend\\w+|\\bdo zero\\b");
    private static final Pattern NORMAL = Pattern.compile(
            "\\b(modo|jeito|forma) normal\\b|\\bmais (complet|detalh|tecnic)\\w+|\\baprofund\\w+");
    private static final Pattern MODE_REQUEST = Pattern.compile(
            "\\bexpli\\w+|\\bnao entend\\w+|\\bsou (iniciante|leig[oa])\\b|\\bestou comecando\\b|^(mais|modo|jeito) \\w+[.!?]*$");

    private static final Pattern AMOUNT = Pattern.compile(
            "(?<![\\w.,])(\\d{1,3}(?:\\.\\d{3})+|\\d+)(?:,(\\d{1,2}))?(?![\\d.,]*\\d)\\s*(mil\\b)?(?!\\s*(?:%|por cento|anos?\\b|mes(?:es)?\\b))");
    /** "Tesouro Selic 2031": o número é o vencimento. */
    private static final Pattern BOND_YEAR = Pattern.compile("(selic|prefixado|ipca\\+?|tesouro) 20\\d{2}\\b");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999");

    private InvestmentGuide() {
    }

    /** Vazio quando a pergunta não é sobre investimentos. */
    static Optional<AiReply> answer(AiRequest request) {
        String q = LocalAiClient.normalize(request.message());
        InvestmentAllocation wallet = request.context().investments();

        if (InvestmentTargetMessage.isClear(request.message())) {
            return reply("Pronto, apaguei a sua divisão. Quando quiser, é só me dizer outra.", ASK_TARGET, ASK_PORTFOLIO);
        }
        var target = InvestmentTargetMessage.read(request.message());
        if (target.isPresent()) return Optional.of(targetReply(target.get(), wallet));

        boolean explain = EXPLAIN.matcher(q).find();
        if (!explain && OTHER_SUBJECT.matcher(q).find()) return Optional.empty();

        List<InvestmentTopic> topics = InvestmentTopic.in(q);
        BigDecimal amount = amount(q);
        boolean wantsContribution = CONTRIBUTION.matcher(q).find()
                || amount != null && !INCOME.matcher(q).find() && (INVEST_VERB.matcher(q).find()
                || PUT_VERB.matcher(q).find() && (!topics.isEmpty() || q.contains("invest")));
        boolean pick = PICK.matcher(q).find() && !topics.isEmpty();
        if (!explain && wantsContribution) return Optional.of(contribution(wallet, amount));
        if (!explain && DIVISION.matcher(q).find() && !SHARED_BILLS.matcher(q).find()) return Optional.of(chooseTarget(wallet));
        if ((!explain || topics.isEmpty()) && !pick && isPortfolio(q)) return Optional.of(portfolio(wallet));

        boolean easy = easyMode(q, request.history());
        if (!topics.isEmpty()) return Optional.of(explanation(topics, easy, pick));

        if (MODE_REQUEST.matcher(q).find() && (EASY.matcher(q).find() || NORMAL.matcher(q).find())) {
            InvestmentTopic last = lastTopic(request.history());
            if (last != null) return Optional.of(explanation(List.of(last), easy, false));
            if (q.contains("iniciante") || q.contains("comecando")) return Optional.of(menu(easy));
            return Optional.empty();
        }
        return INVESTING.matcher(q).find() ? Optional.of(menu(easy)) : Optional.empty();
    }

    // ---------- Explicações ----------

    private static AiReply explanation(List<InvestmentTopic> topics, boolean easy, boolean pick) {
        List<InvestmentTopic> shown = topics.stream().limit(2).toList();
        String text = shown.stream().map(t -> t.explain(easy)).collect(Collectors.joining("\n\n"));
        if (pick) {
            text = "Não indico qual comprar ou vender: isso depende do seu prazo, do risco que você aceita e só um "
                    + "profissional registrado na CVM pode recomendar. O que posso fazer é explicar como funciona:\n\n" + text;
        }
        InvestmentTopic main = shown.getFirst();
        List<String> suggestions = new ArrayList<>();
        suggestions.add("Explica %s no modo %s".formatted(main.title(), easy ? "normal" : "fácil"));
        for (InvestmentTopic t : InvestmentTopic.values()) {
            if (!shown.contains(t) && suggestions.size() < 4) suggestions.add("Explica " + t.title());
        }
        suggestions.add(ASK_PORTFOLIO);
        return new AiReply(text, "LOCAL", suggestions);
    }

    private static AiReply menu(boolean easy) {
        String intro = easy
                ? "Vamos com calma, do jeito fácil. Antes de investir, vale ter uma reserva para emergências em algo "
                + "que dê para tirar a qualquer hora. Depois, é escolher onde o dinheiro vai trabalhar."
                : "Posso explicar cada tipo de investimento, mostrar como está a sua carteira e calcular um aporte "
                + "pela divisão que você escolher.";
        return new AiReply(intro + "\n\nPosso explicar:\n"
                + "• **Renda fixa:** você empresta dinheiro e já conhece a regra do rendimento.\n"
                + "• **Tesouro Direto:** renda fixa em que quem pega emprestado é o governo.\n"
                + "• **Fundos imobiliários:** pedaços de imóveis ou de títulos do setor, negociados na bolsa.\n"
                + "• **Renda variável:** ações e ETFs, sem rendimento garantido.\n\n"
                + "Sobre qual você quer saber?", "LOCAL",
                List.of("Explica renda fixa", "Explica Tesouro Direto", "Explica fundo imobiliário",
                        "Explica renda variável", ASK_PORTFOLIO));
    }

    /** O modo pedido agora ou, se nada foi pedido, o último da conversa recente. */
    private static boolean easyMode(String q, List<AiRequest.HistoryItem> history) {
        if (NORMAL.matcher(q).find()) return false;
        if (EASY.matcher(q).find()) return true;
        for (String previous : userMessages(history)) {
            boolean aboutMode = MODE_REQUEST.matcher(previous).find() || !InvestmentTopic.in(previous).isEmpty();
            if (!aboutMode) continue;
            if (NORMAL.matcher(previous).find()) return false;
            if (EASY.matcher(previous).find()) return true;
        }
        return false;
    }

    private static InvestmentTopic lastTopic(List<AiRequest.HistoryItem> history) {
        return userMessages(history).stream().map(InvestmentTopic::in).filter(t -> !t.isEmpty())
                .map(List::getFirst).findFirst().orElse(null);
    }

    /** Perguntas anteriores da pessoa, da mais nova para a mais antiga, normalizadas. */
    private static List<String> userMessages(List<AiRequest.HistoryItem> history) {
        return history.reversed().stream().filter(h -> h.role().equals("user"))
                .map(h -> LocalAiClient.normalize(h.content())).toList();
    }

    // ---------- Carteira ----------

    private static boolean isPortfolio(String q) {
        if (!PORTFOLIO.matcher(q).find()) return false;
        boolean cash = q.contains("carteira") && !q.contains("invest") && CASH_WALLET.matcher(q).find();
        return !cash;
    }

    private static AiReply portfolio(InvestmentAllocation wallet) {
        if (isEmpty(wallet)) {
            return new AiReply("Ainda não há investimentos no Nummia. Na aba **Investimentos** você pode lançar à mão ou "
                    + "importar a planilha de Posição da B3. Depois eu mostro como a sua carteira está dividida.", "LOCAL",
                    List.of("Explica renda fixa", "Explica Tesouro Direto", "Explica fundo imobiliário"));
        }
        StringBuilder sb = new StringBuilder("Você tem **R$ %s** investidos:\n%s".formatted(brl(wallet.total()), lines(wallet)));
        if (wallet.profitPercent() != null) {
            sb.append("\n\nResultado: R$ %s (%s%%), contando só os investimentos em que o valor aplicado é conhecido."
                    .formatted(brl(wallet.profit()), pct(wallet.profitPercent())));
        }
        String attention = attention(wallet);
        if (!attention.isEmpty()) sb.append("\n\n").append(attention);
        if (wallet.hasTarget()) {
            sb.append("\n\nMe diga o valor do próximo aporte e eu calculo onde ele deixa a carteira mais perto da sua divisão.");
            return new AiReply(sb.toString(), "LOCAL", List.of(ASK_CONTRIBUTION, "Quero mudar minha divisão", "Explica fundo imobiliário"));
        }
        sb.append("\n\nSe você me disser a divisão que quer ter, eu calculo onde colocar os próximos aportes.");
        return new AiReply(sb.toString(), "LOCAL", List.of(ASK_TARGET, "Explica renda fixa", "Explica fundo imobiliário"));
    }

    private static String lines(InvestmentAllocation wallet) {
        return wallet.shares().stream()
                .map(s -> "• %s: R$ %s (%s%%)".formatted(s.assetClass().label(), brl(s.balance()), pct(s.percent()))
                        + (s.targetPercent() == null ? "" : ", sua divisão pede %s%%".formatted(pct(s.targetPercent()))))
                .collect(Collectors.joining("\n"));
    }

    /** Concentração, como fato: o que pesa mais e o que isso quer dizer. */
    private static String attention(InvestmentAllocation wallet) {
        List<String> notes = new ArrayList<>();
        Share top = wallet.shares().getFirst();
        if (top.assetClass() != AssetClass.FIXED_INCOME && top.percent().compareTo(CONCENTRATED_CLASS) >= 0) {
            notes.add("• %s são a maior parte da carteira (%s%%). Se essa classe cair, quase tudo cai junto."
                    .formatted(top.assetClass() == AssetClass.VARIABLE ? "Ativos de renda variável" : top.assetClass().label(),
                            pct(top.percent())));
        }
        var largest = wallet.largest();
        if (largest != null && largest.percent().compareTo(CONCENTRATED_ASSET) >= 0) {
            notes.add("• %s sozinho é %s%% da carteira.".formatted(largest.name(), pct(largest.percent())));
        }
        return notes.isEmpty() ? "" : "**Pontos de atenção**\n" + String.join("\n", notes);
    }

    // ---------- Divisão e aporte ----------

    private static AiReply targetReply(Map<AssetClass, BigDecimal> target, InvestmentAllocation wallet) {
        String list = target.entrySet().stream().map(e -> "• %s: %s%%".formatted(e.getKey().label(), pct(e.getValue())))
                .collect(Collectors.joining("\n"));
        if (!InvestmentTargetMessage.isComplete(target)) {
            return new AiReply("Entendi assim:\n%s\n\nMas isso soma **%s%%**. Me mande de novo com o total dando 100%%."
                    .formatted(list, pct(InvestmentTargetMessage.sum(target))), "LOCAL", List.of(ASK_PORTFOLIO));
        }
        String text = "Anotei a sua divisão:\n%s\n\nMe diga o valor do aporte (por exemplo, \"vou aportar 500\") e eu calculo quanto vai em cada uma. Para mudar, mande a nova divisão; para apagar, diga \"apaga minha divisão\"."
                .formatted(list);
        return new AiReply(text, "LOCAL", isEmpty(wallet) ? List.of(ASK_CONTRIBUTION)
                : List.of(ASK_CONTRIBUTION, ASK_PORTFOLIO));
    }

    private static AiReply chooseTarget(InvestmentAllocation wallet) {
        String today = isEmpty(wallet) ? "" : "\n\nHoje a sua carteira está assim:\n" + lines(wallet);
        return new AiReply("A divisão quem escolhe é você; eu faço a conta. Para decidir, pense em:\n"
                + "• **Prazo:** dinheiro que você vai usar logo combina com menos oscilação.\n"
                + "• **Risco:** quanto você aguenta ver cair sem vender no susto.\n"
                + "• **Reserva:** separe antes o dinheiro de emergência." + today
                + "\n\nDepois me mande as porcentagens somando 100%, neste formato: \"X% renda fixa, Y% FIIs e Z% ações\".",
                "LOCAL", List.of("Explica renda fixa", "Explica fundo imobiliário", "Explica renda variável"));
    }

    private static AiReply contribution(InvestmentAllocation wallet, BigDecimal amount) {
        if (wallet == null || !wallet.hasTarget()) return chooseTarget(wallet);
        if (amount == null) {
            return new AiReply("De quanto vai ser o aporte? Me mande o valor, como \"vou aportar 500\".\n\nHoje está assim:\n"
                    + lines(wallet), "LOCAL", List.of(ASK_CONTRIBUTION, "Quero mudar minha divisão"));
        }
        Map<Share, BigDecimal> split = split(wallet, amount);
        String list = split.entrySet().stream().filter(e -> e.getValue().signum() > 0)
                .map(e -> "• %s: **R$ %s**".formatted(e.getKey().assetClass().label(), brl(e.getValue())))
                .collect(Collectors.joining("\n"));
        BigDecimal total = wallet.total().add(amount);
        String after = split.entrySet().stream()
                .map(e -> "• %s: %s%% (sua divisão pede %s%%)".formatted(e.getKey().assetClass().label(),
                        pct(e.getKey().balance().add(e.getValue()).multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP)),
                        pct(e.getKey().targetPercent())))
                .collect(Collectors.joining("\n"));
        return new AiReply(("Para chegar mais perto da divisão que você escolheu, o aporte de R$ %s ficaria assim:\n%s\n\n"
                + "Com isso, a carteira fica:\n%s\n\nÉ só a conta da sua divisão, não uma recomendação de investimento. "
                + "Qual ativo comprar em cada classe é escolha sua.").formatted(brl(amount), list, after),
                "LOCAL", List.of(ASK_PORTFOLIO, "Quero mudar minha divisão"));
    }

    /**
     * Reparte o aporte entre as classes abaixo da divisão, na proporção do que falta em cada uma. Nada
     * é vendido: uma classe acima da divisão só deixa de receber.
     */
    static Map<Share, BigDecimal> split(InvestmentAllocation wallet, BigDecimal amount) {
        BigDecimal total = wallet.total().add(amount);
        Map<Share, BigDecimal> missing = new LinkedHashMap<>();
        for (Share s : wallet.shares()) {
            BigDecimal goal = total.multiply(s.targetPercent()).divide(HUNDRED, 6, RoundingMode.HALF_UP);
            missing.put(s, goal.subtract(s.balance()).max(BigDecimal.ZERO));
        }
        BigDecimal sum = missing.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<Share, BigDecimal> split = new LinkedHashMap<>();
        missing.forEach((s, m) -> split.put(s, amount.multiply(m).divide(sum, 2, RoundingMode.DOWN)));
        // Os centavos do arredondamento vão para a classe que mais recebe.
        BigDecimal rest = amount.subtract(split.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        Share biggest = split.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey();
        split.merge(biggest, rest, BigDecimal::add);
        return split;
    }

    /** O valor em reais escrito na mensagem: "500", "R$ 1.500,00", "2 mil". Porcentagens e prazos não contam. */
    static BigDecimal amount(String q) {
        Matcher m = AMOUNT.matcher(BOND_YEAR.matcher(q).replaceAll("$1"));
        while (m.find()) {
            BigDecimal v = new BigDecimal(m.group(1).replace(".", "") + (m.group(2) == null ? "" : "." + m.group(2)));
            if (m.group(3) != null) v = v.multiply(BigDecimal.valueOf(1000));
            if (v.signum() > 0 && v.compareTo(MAX_AMOUNT) <= 0) return v.setScale(2, RoundingMode.HALF_UP);
        }
        return null;
    }

    private static boolean isEmpty(InvestmentAllocation wallet) {
        return wallet == null || wallet.total().signum() == 0;
    }

    private static Optional<AiReply> reply(String text, String... suggestions) {
        return Optional.of(new AiReply(text, "LOCAL", List.of(suggestions)));
    }
}
