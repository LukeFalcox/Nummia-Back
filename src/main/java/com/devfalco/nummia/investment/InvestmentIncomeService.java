package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.investment.b3.B3MovementParser.Movement;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.AssetIncome;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.History;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.MonthHistory;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse.MonthIncome;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/** Renda passiva e preço médio, a partir da planilha de Movimentação da B3. */
@Service
@RequiredArgsConstructor
public class InvestmentIncomeService {

    private final InvestmentMovementRepository movements;
    private final InvestmentRepository investments;
    private final OpenFinanceConnectionRepository connections;

    /**
     * Guarda as movimentações, trocando as que já existiam no mesmo período: dá para enviar um ano de
     * cada vez, ou a mesma planilha de novo, sem contar nada em dobro.
     */
    @Transactional
    public int replacePeriod(UUID userId, List<Movement> rows) {
        LocalDate from = rows.stream().map(Movement::date).min(Comparator.naturalOrder()).orElseThrow();
        LocalDate to = rows.stream().map(Movement::date).max(Comparator.naturalOrder()).orElseThrow();
        movements.deletePeriod(userId, from, to);
        List<InvestmentMovement> entities = new ArrayList<>(rows.size());
        for (Movement r : rows) {
            InvestmentMovement m = new InvestmentMovement();
            m.setUserId(userId);
            m.setDate(r.date());
            m.setCredit(r.credit());
            m.setKind(r.kind());
            m.setProduct(r.product());
            m.setTicker(r.ticker());
            m.setQuantity(r.quantity());
            m.setUnitPrice(r.unitPrice());
            m.setAmount(r.amount());
            entities.add(m);
        }
        movements.saveAllAndFlush(entities);
        return entities.size();
    }

    @Transactional
    public void clear(UUID userId) {
        movements.deleteAllOf(userId);
    }

    /**
     * Preenche o valor aplicado dos ativos da planilha de Posição (que não o informa) com o preço
     * médio, só quando a quantidade das duas planilhas é a mesma. Vale também para os ativos do Open
     * Finance, que mantém o valor aplicado informado pela instituição quando não há preço médio.
     */
    @Transactional
    public void fillInvestedAmounts(UUID userId) {
        Map<String, PortfolioLedger.Holding> holdings = PortfolioLedger.replay(movements.findByUserIdOrderByDateAsc(userId));
        List<Investment> listed = listed(userId);
        Map<String, BigDecimal> quantities = quantities(listed);
        for (Investment i : listed) {
            PortfolioLedger.Holding h = holdings.get(code(i));
            BigDecimal average = h == null || !same(h.quantity, quantities.get(code(i))) ? null : h.averagePrice();
            if (average == null && i.getSource() == InvestmentSource.OPEN_FINANCE) continue;
            i.setInvestedAmount(average == null ? null
                    : average.multiply(i.getQuantity()).setScale(2, RoundingMode.HALF_UP));
        }
        investments.saveAll(listed);
    }

    /** Média mensal de proventos (null se a Movimentação nunca foi importada). */
    @Transactional(readOnly = true)
    public BigDecimal monthlyAverage(UUID userId) {
        return monthlyAverage(movements.findByUserIdOrderByDateAsc(userId));
    }

    @Transactional(readOnly = true)
    public InvestmentIncomeResponse income(UUID userId) {
        List<InvestmentMovement> all = movements.findByUserIdOrderByDateAsc(userId);
        if (all.isEmpty()) return new InvestmentIncomeResponse(null, null, null, Money.zero(), List.of(), List.of(), List.of(),
                new History(List.of(), List.of()));
        LocalDate to = all.getLast().getDate();
        Map<YearMonth, BigDecimal> byMonth = new LinkedHashMap<>();
        for (int i = 11; i >= 0; i--) byMonth.put(YearMonth.from(to).minusMonths(i), Money.zero());
        for (InvestmentMovement m : all) {
            if (PortfolioLedger.isIncome(m)) {
                byMonth.computeIfPresent(YearMonth.from(m.getDate()), (k, v) -> v.add(PortfolioLedger.incomeAmount(m)));
            }
        }
        return new InvestmentIncomeResponse(all.getFirst().getDate(), to, monthlyAverage(all), last12Months(all, to),
                byMonth.entrySet().stream().map(e -> new MonthIncome(e.getKey().toString(), e.getValue())).toList(),
                assets(userId, all, to), IncomeForecast.of(all, currentQuantities(userId, all), YearMonth.now()),
                history(userId, all));
    }

    /**
     * Quanto estava investido e quanto já tinha vindo de proventos no fim de cada mês. Um ativo sem o
     * histórico completo sai das duas somas: só um lado dele mostraria um rendimento errado.
     */
    private History history(UUID userId, List<InvestmentMovement> all) {
        YearMonth last = YearMonth.from(all.getLast().getDate());
        Map<YearMonth, Map<String, PortfolioLedger.Holding>> snapshots = new LinkedHashMap<>();
        for (YearMonth m = YearMonth.from(all.getFirst().getDate()); !m.isAfter(last); m = m.plusMonths(1)) {
            snapshots.put(m, PortfolioLedger.replay(all, m.atEndOfMonth()));
        }
        Set<String> excluded = excluded(userId, all, snapshots.get(last));
        snapshots.values().forEach(holdings -> holdings.forEach((ticker, h) -> {
            if (h.incomplete) excluded.add(ticker);
        }));

        List<MonthHistory> months = new ArrayList<>();
        snapshots.forEach((month, holdings) -> {
            BigDecimal invested = holdings.entrySet().stream().filter(e -> !excluded.contains(e.getKey()))
                    .map(e -> e.getValue().cost).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal received = all.stream()
                    .filter(m -> PortfolioLedger.isIncome(m) && m.getTicker() != null)
                    .filter(m -> !excluded.contains(m.getTicker()) && !YearMonth.from(m.getDate()).isAfter(month))
                    .map(PortfolioLedger::incomeAmount).reduce(Money.zero(), BigDecimal::add);
            months.add(new MonthHistory(month.toString(), invested.setScale(2, RoundingMode.HALF_EVEN), received));
        });
        return new History(months, List.copyOf(excluded));
    }

    /** Ativos que pagaram sem aparecer a compra, ou que não batem com a Posição. */
    private Set<String> excluded(UUID userId, List<InvestmentMovement> all, Map<String, PortfolioLedger.Holding> latest) {
        Set<String> out = new TreeSet<>();
        for (InvestmentMovement m : all) {
            if (PortfolioLedger.isIncome(m) && m.getTicker() != null && !latest.containsKey(m.getTicker())) {
                out.add(m.getTicker());
            }
        }
        Map<String, BigDecimal> position = quantities(listed(userId));
        if (!position.isEmpty()) {
            latest.forEach((ticker, h) -> {
                if (h.open() && !same(h.quantity, position.get(ticker))) out.add(ticker);
            });
        }
        return out;
    }

    /** Quantidade de cada ativo hoje: vale a planilha mais nova, a de Posição ou a de Movimentação. */
    private Map<String, BigDecimal> currentQuantities(UUID userId, List<InvestmentMovement> all) {
        List<Investment> listed = listed(userId);
        Map<String, BigDecimal> position = quantities(listed);
        LocalDate positionDate = positionDate(listed);
        Map<String, BigDecimal> out = new HashMap<>(position);
        PortfolioLedger.replay(all).forEach((ticker, h) -> {
            // Sem data: só trocou de corretora, a planilha não mostra quantidade nenhuma.
            if (h.lastChange != null && (positionDate == null || !h.lastChange.isBefore(positionDate))) {
                out.put(ticker, h.quantity);
            }
        });
        return out;
    }

    private List<AssetIncome> assets(UUID userId, List<InvestmentMovement> all, LocalDate to) {
        Map<String, List<InvestmentMovement>> byAsset = new LinkedHashMap<>();
        for (InvestmentMovement m : all) {
            byAsset.computeIfAbsent(m.getTicker() != null ? m.getTicker() : m.getProduct(), k -> new ArrayList<>()).add(m);
        }
        Map<String, PortfolioLedger.Holding> holdings = PortfolioLedger.replay(all);
        List<Investment> listed = listed(userId);
        Map<String, BigDecimal> position = quantities(listed);
        LocalDate positionDate = positionDate(listed);
        List<AssetIncome> out = new ArrayList<>();
        byAsset.forEach((key, rows) -> {
            InvestmentMovement last = rows.getLast();
            BigDecimal total = rows.stream().filter(PortfolioLedger::isIncome).map(PortfolioLedger::incomeAmount)
                    .reduce(Money.zero(), BigDecimal::add);
            PortfolioLedger.Holding h = holdings.get(key);
            BigDecimal quantity = h == null ? BigDecimal.ZERO : h.quantity;
            boolean incomplete = h != null && h.incomplete;
            if (h != null && h.open() && !position.isEmpty()) {
                BigDecimal real = position.get(key);
                if (real == null && h.lastChange.isBefore(positionDate)) {
                    quantity = BigDecimal.ZERO; // a Posição, mais nova, diz que o ativo saiu da carteira
                    incomplete = false;
                } else if (!same(h.quantity, real)) {
                    incomplete = true;
                }
            }
            if (total.signum() == 0 && quantity.signum() == 0) return;
            BigDecimal average = incomplete || quantity.signum() == 0 ? null : h.averagePrice();
            out.add(new AssetIncome(last.getProduct(), last.getTicker(), quantity,
                    average == null ? null : average.setScale(4, RoundingMode.HALF_UP), incomplete,
                    last12Months(rows, to), total));
        });
        out.sort(Comparator.comparing(AssetIncome::last12Months).thenComparing(AssetIncome::total).reversed());
        return out;
    }

    private static BigDecimal monthlyAverage(List<InvestmentMovement> all) {
        if (all.isEmpty()) return null;
        LocalDate from = all.getFirst().getDate();
        LocalDate to = all.getLast().getDate();
        long months = Math.clamp(ChronoUnit.MONTHS.between(from, to) + 1, 1, 12);
        return last12Months(all, to).divide(BigDecimal.valueOf(months), 2, RoundingMode.HALF_EVEN);
    }

    private static BigDecimal last12Months(List<InvestmentMovement> rows, LocalDate to) {
        LocalDate after = to.minusMonths(12);
        return rows.stream().filter(m -> PortfolioLedger.isIncome(m) && m.getDate().isAfter(after))
                .map(PortfolioLedger::incomeAmount).reduce(Money.zero(), BigDecimal::add);
    }

    /**
     * Ativos com código e quantidade (ações, FIIs, ETFs, BDRs) da Posição da B3 ou, sem ela, do Open
     * Finance. Nunca as duas: são a mesma carteira e a quantidade dobraria.
     */
    private List<Investment> listed(UUID userId) {
        List<Investment> b3 = listed(userId, InvestmentSource.B3);
        return b3.isEmpty() ? listed(userId, InvestmentSource.OPEN_FINANCE) : b3;
    }

    private List<Investment> listed(UUID userId, InvestmentSource source) {
        return investments.findByUserIdAndSource(userId, source).stream()
                .filter(i -> i.getCode() != null && i.getQuantity() != null)
                .filter(i -> i.getType() == InvestmentType.EQUITY || i.getType() == InvestmentType.ETF
                        || i.getType() == InvestmentType.MUTUAL_FUND)
                .toList();
    }

    private LocalDate positionDate(List<Investment> listed) {
        if (listed.isEmpty()) return null;
        Investment first = listed.getFirst();
        // No Open Finance a linha é atualizada no lugar: vale a última sincronização.
        Instant at = first.getSource() == InvestmentSource.OPEN_FINANCE
                ? connections.findByUserIdOrderByCreatedAtAsc(first.getUserId()).stream()
                        .map(OpenFinanceConnection::getLastSyncedAt).filter(Objects::nonNull)
                        .min(Comparator.naturalOrder()).orElse(first.getCreatedAt())
                : first.getCreatedAt();
        return LocalDate.ofInstant(at, ZoneId.systemDefault());
    }

    private static Map<String, BigDecimal> quantities(List<Investment> listed) {
        Map<String, BigDecimal> out = new HashMap<>();
        for (Investment i : listed) out.merge(code(i), i.getQuantity(), BigDecimal::add);
        return out;
    }

    private static String code(Investment i) {
        return i.getCode().trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static boolean same(BigDecimal a, BigDecimal b) {
        return Objects.nonNull(b) && a.subtract(b).abs().compareTo(new BigDecimal("0.0001")) <= 0;
    }
}
