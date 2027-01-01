package com.devfalco.nummia.investment;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Refaz a quantidade e o custo de cada ativo a partir das movimentações da B3, para o preço médio:
 * compra soma, venda tira pelo preço médio, desdobramento muda só a quantidade e troca de código
 * (fusão, incorporação) leva o custo junto. Quando a planilha não basta para saber o custo, a
 * posição fica marcada como incompleta, em vez de mostrar um preço médio errado.
 */
final class PortfolioLedger {

    private static final BigDecimal TOLERANCE = new BigDecimal("0.000001");
    private static final Set<String> INCOME = Set.of("rendimento", "dividendo", "juros sobre capital proprio",
            "pagamento de juros");

    static final class Holding {
        BigDecimal quantity = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        boolean incomplete;
        LocalDate lastChange;

        boolean open() {
            return quantity.compareTo(TOLERANCE) > 0;
        }

        /** Preço médio, ou null se a posição está zerada ou o custo não é conhecido. */
        BigDecimal averagePrice() {
            return !open() || incomplete ? null : cost.divide(quantity, MathContext.DECIMAL64);
        }

        private void add(BigDecimal q, BigDecimal value) {
            quantity = quantity.add(q);
            cost = cost.add(value);
        }

        private void remove(BigDecimal q) {
            if (q.subtract(quantity).compareTo(TOLERANCE) > 0) {
                incomplete = true; // saiu mais do que a planilha mostra entrar: falta histórico
                quantity = BigDecimal.ZERO;
                cost = BigDecimal.ZERO;
                return;
            }
            BigDecimal left = quantity.subtract(q);
            cost = left.compareTo(TOLERANCE) <= 0 ? BigDecimal.ZERO
                    : cost.multiply(left).divide(quantity, MathContext.DECIMAL64);
            quantity = left;
            if (!open()) close();
        }

        private void close() {
            quantity = BigDecimal.ZERO;
            cost = BigDecimal.ZERO;
            incomplete = false;
        }
    }

    private PortfolioLedger() {
    }

    static boolean isIncome(InvestmentMovement m) {
        return INCOME.contains(m.getKind()) && m.getAmount() != null;
    }

    /** Provento com sinal: estorno (Debito) tira. */
    static BigDecimal incomeAmount(InvestmentMovement m) {
        return m.isCredit() ? m.getAmount() : m.getAmount().negate();
    }

    static Map<String, Holding> replay(List<InvestmentMovement> all) {
        return replay(all, LocalDate.MAX);
    }

    /** A carteira como estava no fim do dia {@code until}. */
    static Map<String, Holding> replay(List<InvestmentMovement> all, LocalDate until) {
        Map<String, Holding> holdings = new TreeMap<>();
        TreeMap<LocalDate, List<InvestmentMovement>> days = new TreeMap<>();
        for (InvestmentMovement m : all) {
            if (m.getTicker() != null && m.getQuantity() != null && !isIncome(m) && !m.getDate().isAfter(until)) {
                days.computeIfAbsent(m.getDate(), d -> new java.util.ArrayList<>()).add(m);
            }
        }
        for (List<InvestmentMovement> day : days.values()) {
            // Numa troca de código, confere primeiro o antigo (em carteira) e só depois abre o novo.
            Set<String> held = new java.util.HashSet<>();
            holdings.forEach((ticker, h) -> { if (h.open()) held.add(ticker); });
            day.sort(Comparator.comparingInt(PortfolioLedger::order).thenComparing(m -> !held.contains(m.getTicker())));
            Map<String, BigDecimal> transfers = new HashMap<>();
            for (InvestmentMovement m : day) {
                if (m.getKind().equals("transferencia")) {
                    transfers.merge(m.getTicker(), m.isCredit() ? m.getQuantity() : m.getQuantity().negate(), BigDecimal::add);
                } else {
                    apply(holdings, m, day, all);
                }
            }
            transfers.forEach((ticker, net) -> transfer(holding(holdings, ticker), net, day.getFirst().getDate()));
        }
        return holdings;
    }

    private static Holding holding(Map<String, Holding> holdings, String ticker) {
        return holdings.computeIfAbsent(ticker, t -> new Holding());
    }

    /** No mesmo dia: eventos do ativo, compras, vendas e, por fim, frações. */
    private static int order(InvestmentMovement m) {
        return switch (m.getKind()) {
            case "incorporacao" -> 0;
            case "atualizacao" -> 1;
            case "transferencia - liquidacao", "compra", "venda" -> m.isCredit() ? 3 : 4;
            case "fracao em ativos" -> 5;
            default -> 2;
        };
    }

    private static void apply(Map<String, Holding> holdings, InvestmentMovement m, List<InvestmentMovement> day,
                              List<InvestmentMovement> all) {
        BigDecimal q = m.getQuantity();
        switch (m.getKind()) {
            case "transferencia - liquidacao", "compra", "venda" -> {
                Holding h = touch(holdings, m);
                if (!m.isCredit()) {
                    h.remove(q);
                } else {
                    if (m.getAmount() == null) h.incomplete = true;
                    h.add(q, m.getAmount() == null ? BigDecimal.ZERO : m.getAmount());
                }
            }
            case "desdobro", "bonificacao em ativos" -> {
                // Ações a mais; na bonificação, a B3 pode informar o custo atribuído pela empresa.
                Holding h = touch(holdings, m);
                if (!h.open()) h.incomplete = true;
                h.add(q, m.getAmount() == null ? BigDecimal.ZERO : m.getAmount());
            }
            case "fracao em ativos" -> touch(holdings, m).remove(q);
            case "amortizacao" -> {
                // Devolução de parte do que foi aplicado: reduz o custo, não a quantidade.
                Holding h = touch(holdings, m);
                if (m.getAmount() != null) h.cost = h.cost.subtract(m.getAmount()).max(BigDecimal.ZERO);
            }
            case "grupamento" -> touch(holdings, m).incomplete = true;
            case "incorporacao" -> {
                Holding h = touch(holdings, m);
                h.add(q, BigDecimal.ZERO);
                h.incomplete = true;
            }
            case "atualizacao" -> update(holdings, m, day, all);
            default -> {
                // Direitos de subscrição, resgates, leilões de fração, empréstimos: não mudam o custo.
            }
        }
    }

    /** "Atualização" informa a quantidade depois de um evento; num código novo, é a troca do antigo. */
    private static void update(Map<String, Holding> holdings, InvestmentMovement m, List<InvestmentMovement> day,
                               List<InvestmentMovement> all) {
        Holding current = holdings.get(m.getTicker());
        if (current != null && current.quantity.subtract(m.getQuantity()).abs().compareTo(TOLERANCE) <= 0) return;
        Holding h = touch(holdings, m);
        if (h.open()) {
            h.quantity = m.getQuantity();
            h.incomplete = true;
            return;
        }
        List<Holding> replaced = day.stream()
                .filter(o -> !o.getTicker().equals(m.getTicker()))
                .filter(o -> o.getKind().equals("atualizacao") || o.getKind().equals("incorporacao"))
                .map(InvestmentMovement::getTicker).distinct()
                .filter(t -> holdings.containsKey(t) && holdings.get(t).open() && endsAt(t, m.getDate(), all))
                .map(holdings::get).toList();
        h.quantity = m.getQuantity();
        if (replaced.size() == 1) {
            Holding old = replaced.getFirst();
            h.cost = old.cost;
            h.incomplete = old.incomplete;
            old.close();
            old.lastChange = m.getDate();
        } else {
            h.incomplete = true;
        }
    }

    /** O código antigo não é mais negociado nem atualizado depois da troca. */
    private static boolean endsAt(String ticker, LocalDate date, List<InvestmentMovement> all) {
        return all.stream().noneMatch(m -> ticker.equals(m.getTicker()) && m.getDate().isAfter(date)
                && (m.getKind().equals("transferencia - liquidacao") || m.getKind().equals("atualizacao")));
    }

    /** Troca de corretora: sai de uma e entra na outra. Só a sobra muda a quantidade. */
    private static void transfer(Holding h, BigDecimal net, LocalDate date) {
        if (net.abs().compareTo(TOLERANCE) <= 0) return;
        h.lastChange = date;
        if (net.signum() < 0) {
            h.remove(net.negate());
        } else {
            if (net.compareTo(BigDecimal.ONE) >= 0) h.incomplete = true; // veio de fora, custo desconhecido
            h.add(net, BigDecimal.ZERO);
        }
    }

    private static Holding touch(Map<String, Holding> holdings, InvestmentMovement m) {
        Holding h = holding(holdings, m.getTicker());
        h.lastChange = m.getDate();
        return h;
    }
}
