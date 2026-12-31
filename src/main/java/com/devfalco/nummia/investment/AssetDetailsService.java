package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.investment.dto.AssetDetailsResponse;
import com.devfalco.nummia.investment.dto.AssetDetailsResponse.DividendYield;
import com.devfalco.nummia.investment.dto.AssetDetailsResponse.Payment;
import com.devfalco.nummia.investment.dto.AssetDetailsResponse.YieldSource;
import com.devfalco.nummia.investment.dto.InvestmentResponse;
import com.devfalco.nummia.investment.fundamentals.CompanyData;
import com.devfalco.nummia.investment.fundamentals.FundData;
import com.devfalco.nummia.investment.fundamentals.FundamentalsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tela de um ativo: o preço vem da bolsa ou da carteira da pessoa e o resto, dos dados públicos da CVM. */
@Service
@RequiredArgsConstructor
public class AssetDetailsService {

    private static final ZoneId BRAZIL = ZoneId.of("America/Sao_Paulo");
    /** O F no fim é o código do mercado fracionário (PETR4F). */
    private static final Pattern TICKER = Pattern.compile("^\\s*([A-Z][A-Z0-9]{3}\\d{1,2})F?\\b");
    private static final Set<String> SPLITS = Set.of("desdobro", "grupamento", "bonificacao em ativos");
    private static final int MAX_PAYMENTS = 24;
    /** A Movimentação importada há mais tempo que isso não mostra os últimos 12 meses inteiros. */
    private static final int MAX_IMPORT_AGE_DAYS = 45;
    /*
     * Fora dessas faixas, o mais provável é preço e valor patrimonial em bases diferentes (desdobro ou
     * grupamento recente, quantidade em milhares), não uma pechincha.
     */
    private static final double[] FUND_PRICE_TO_BOOK = {0.15, 4};
    private static final double[] COMPANY_PRICE_TO_BOOK = {0.02, 100};

    private static final double MAX_COMPANY_YIELD = 40;

    private final InvestmentRepository investments;
    private final InvestmentMovementRepository movements;
    private final FundamentalsService fundamentals;
    private final StockQuoteService quotes;

    @Transactional(readOnly = true)
    public AssetDetailsResponse details(UUID userId, UUID id) {
        Investment i = investments.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Investimento"));
        String ticker = ticker(i);
        if (ticker == null) {
            return new AssetDetailsResponse(InvestmentResponse.from(i), AssetClass.of(i), null, null, null, null, null,
                    false, null, null, List.of(), null, null, false);
        }
        BigDecimal owned = i.getQuantity() == null || i.getQuantity().signum() <= 0 || i.getBalance().signum() <= 0
                ? null : i.getBalance().divide(i.getQuantity(), MathContext.DECIMAL64);
        StockQuoteClient.Quote quote = quotes.quote(ticker).orElse(null);
        BigDecimal price = quote != null ? quote.price() : owned;
        FundData fund = fundamentals.fund(ticker).orElse(null);
        CompanyData company = fund != null ? null : fundamentals.company(ticker).orElse(null);
        LocalDate reference = fund != null ? fund.referenceDate() : company != null ? company.referenceDate() : null;

        List<InvestmentMovement> all = movements.findByUserIdOrderByDateAsc(userId);
        List<InvestmentMovement> own = all.stream().filter(m -> ticker.equals(m.getTicker())).toList();
        boolean event = reference != null
                && own.stream().anyMatch(m -> SPLITS.contains(m.getKind()) && m.getDate().isAfter(reference));
        BigDecimal priceToBook = null;
        BigDecimal priceToEarnings = null;
        if (!event && price != null) {
            if (fund != null) priceToBook = ratio(price, fund.unitValue(), FUND_PRICE_TO_BOOK);
            if (company != null) {
                priceToBook = ratio(price, company.bookValuePerShare(), COMPANY_PRICE_TO_BOOK);
                // Se nem o P/VP fecha, a quantidade de ações não é confiável.
                if (priceToBook != null || !positive(company.bookValuePerShare())) {
                    priceToEarnings = ratio(price, company.earningsPerShare(), null);
                }
            }
        }

        LocalDate today = LocalDate.now(BRAZIL);
        List<InvestmentMovement> income = own.stream().filter(PortfolioLedger::isIncome).toList();
        List<Payment> payments = payments(income);
        List<Payment> lastYear = payments.stream().filter(p -> p.date().isAfter(today.minusYears(1))).toList();
        boolean recent = !all.isEmpty() && !all.getLast().getDate().isBefore(today.minusDays(MAX_IMPORT_AGE_DAYS));
        DividendYield dividendYield = recent && !splitSince(own, today.minusYears(1))
                ? ownYield(own, lastYear, price, fund != null, today) : null;
        if (dividendYield == null && fund != null && fund.dividendYield12() != null) {
            dividendYield = new DividendYield(fund.dividendYield12(), YieldSource.CVM);
        }
        if (dividendYield == null && company != null && !event && price != null && positive(company.dividendsPerShare12())) {
            BigDecimal percent = company.dividendsPerShare12().multiply(BigDecimal.valueOf(100))
                    .divide(price, 2, RoundingMode.HALF_UP);
            if (percent.doubleValue() <= MAX_COMPANY_YIELD) {
                dividendYield = new DividendYield(percent, YieldSource.COMPANY);
            }
        }
        return new AssetDetailsResponse(InvestmentResponse.from(i), AssetClass.of(i), ticker, round(owned),
                priceToBook, priceToEarnings, dividendYield, event, fund, company,
                payments.reversed().stream().limit(MAX_PAYMENTS).toList(),
                payments.isEmpty() ? null : lastYear.stream().map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                quote, fund == null && company == null && fundamentals.pending());
    }

    static String ticker(Investment i) {
        if (i.getType() != InvestmentType.EQUITY && i.getType() != InvestmentType.ETF
                && i.getType() != InvestmentType.MUTUAL_FUND) return null;
        for (String text : new String[] {i.getCode(), i.getName()}) {
            if (text == null) continue;
            Matcher m = TICKER.matcher(text.toUpperCase(Locale.ROOT));
            if (m.find()) return m.group(1);
        }
        return null;
    }

    private static BigDecimal ratio(BigDecimal price, BigDecimal value, double[] range) {
        if (!positive(value)) return null;
        BigDecimal ratio = price.divide(value, 2, RoundingMode.HALF_UP);
        return range != null && (ratio.doubleValue() < range[0] || ratio.doubleValue() > range[1]) ? null : ratio;
    }

    /** Junta o mesmo provento recebido em mais de uma corretora; estorno desconta. */
    private static List<Payment> payments(List<InvestmentMovement> income) {
        Map<String, Payment> out = new LinkedHashMap<>();
        for (InvestmentMovement m : income) {
            BigDecimal amount = PortfolioLedger.incomeAmount(m);
            String key = m.getDate() + "|" + m.getKind() + "|"
                    + (m.getUnitPrice() == null ? "" : m.getUnitPrice().stripTrailingZeros().toPlainString());
            out.merge(key, new Payment(m.getDate(), m.getKind(), m.getUnitPrice(), amount),
                    (a, b) -> new Payment(a.date(), a.kind(), a.perUnit(), a.amount().add(b.amount())));
        }
        return new ArrayList<>(out.values().stream().filter(p -> p.amount().signum() > 0).toList());
    }

    /**
     * Rendimento pelo que a pessoa recebeu, só se ela tinha o ativo nos 12 meses inteiros: sem venda no
     * período e, nos FIIs, com pagamento em pelo menos 11 meses.
     */
    private static DividendYield ownYield(List<InvestmentMovement> own, List<Payment> lastYear, BigDecimal price,
                                          boolean fund, LocalDate today) {
        LocalDate from = today.minusYears(1);
        if (price == null || lastYear.isEmpty() || own.getFirst().getDate().isAfter(from)) return null;
        if (own.stream().anyMatch(m -> !m.isCredit() && !PortfolioLedger.isIncome(m) && m.getDate().isAfter(from))) return null;
        if (lastYear.stream().anyMatch(p -> !positive(p.perUnit()))) return null;
        if (fund && lastYear.stream().map(p -> YearMonth.from(p.date())).distinct().count() < 11) return null;
        BigDecimal perUnit = lastYear.stream().map(Payment::perUnit).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new DividendYield(perUnit.multiply(BigDecimal.valueOf(100)).divide(price, 2, RoundingMode.HALF_UP),
                YieldSource.MOVEMENTS);
    }

    private static boolean splitSince(List<InvestmentMovement> own, LocalDate date) {
        return own.stream().anyMatch(m -> SPLITS.contains(m.getKind()) && m.getDate().isAfter(date));
    }

    private static boolean positive(BigDecimal v) {
        return v != null && v.signum() > 0;
    }

    private static BigDecimal round(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }
}
