package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.investment.b3.B3PositionParser;
import com.devfalco.nummia.investment.b3.B3MovementParser;
import com.devfalco.nummia.investment.dto.B3ImportResponse;
import com.devfalco.nummia.investment.dto.InvestmentRequest;
import com.devfalco.nummia.investment.dto.InvestmentResponse;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse.TypeShare;
import com.devfalco.nummia.investment.fundamentals.FundamentalsService;
import com.devfalco.nummia.investment.fundamentals.FundamentalsService.Classification;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Carteira de investimentos: lançamentos manuais e totais (manuais + Open Finance). */
@Service
@RequiredArgsConstructor
public class InvestmentService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final InvestmentRepository repository;
    private final InvestmentIncomeService income;
    private final CryptoPriceService crypto;
    private final FundamentalsService fundamentals;

    @Transactional(readOnly = true)
    public List<InvestmentResponse> list(UUID userId) {
        List<Investment> all = repository.findByUserIdOrderByBalanceDesc(userId);
        Map<String, Classification> known = fundamentals.classify(
                all.stream().map(AssetDetailsService::ticker).filter(Objects::nonNull).distinct().toList());
        return all.stream().map(i -> {
            String ticker = AssetDetailsService.ticker(i);
            Classification c = ticker == null ? null : known.get(ticker);
            return c == null ? InvestmentResponse.from(i) : InvestmentResponse.from(i, c.sector(), c.fundType());
        }).toList();
    }

    @Transactional(readOnly = true)
    public InvestmentSummaryResponse summary(UUID userId) {
        List<Investment> all = repository.findByUserIdOrderByBalanceDesc(userId);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal invested = BigDecimal.ZERO;
        BigDecimal balanceWithInvested = BigDecimal.ZERO;
        Map<InvestmentType, BigDecimal> byType = new EnumMap<>(InvestmentType.class);
        Map<InvestmentType, Integer> countByType = new EnumMap<>(InvestmentType.class);
        for (Investment i : all) {
            total = total.add(i.getBalance());
            if (i.getInvestedAmount() != null) {
                invested = invested.add(i.getInvestedAmount());
                balanceWithInvested = balanceWithInvested.add(i.getBalance());
            }
            byType.merge(i.getType(), i.getBalance(), BigDecimal::add);
            countByType.merge(i.getType(), 1, Integer::sum);
        }
        BigDecimal profit = balanceWithInvested.subtract(invested);
        BigDecimal profitPercent = invested.signum() == 0 ? null
                : profit.multiply(HUNDRED).divide(invested, 2, RoundingMode.HALF_UP);
        List<TypeShare> shares = new ArrayList<>();
        for (var e : byType.entrySet()) {
            BigDecimal percent = total.signum() == 0 ? BigDecimal.ZERO
                    : e.getValue().multiply(HUNDRED).divide(total, 2, RoundingMode.HALF_UP);
            shares.add(new TypeShare(e.getKey(), e.getValue(), percent, countByType.get(e.getKey())));
        }
        shares.sort(Comparator.comparing(TypeShare::balance).reversed());
        return new InvestmentSummaryResponse(total, invested, profit, profitPercent, all.size(), shares);
    }

    @Transactional
    public InvestmentResponse create(UUID userId, InvestmentRequest req) {
        Investment i = new Investment();
        i.setUserId(userId);
        i.setSource(InvestmentSource.MANUAL);
        apply(i, req);
        return InvestmentResponse.from(repository.save(i));
    }

    @Transactional
    public InvestmentResponse update(UUID userId, UUID id, InvestmentRequest req) {
        Investment i = manual(userId, id);
        apply(i, req);
        return InvestmentResponse.from(repository.saveAndFlush(i));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        repository.delete(manual(userId, id));
    }

    private Investment manual(UUID userId, UUID id) {
        Investment i = repository.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Investimento"));
        if (i.getSource() != InvestmentSource.MANUAL) {
            throw new BusinessException(i.getSource() == InvestmentSource.B3
                    ? "Este investimento veio da planilha da B3. Para atualizar, importe a planilha de novo."
                    : "Este investimento vem do Open Finance e é atualizado pela instituição.");
        }
        return i;
    }

    /**
     * Aplicações e resgates vindos da importação de extrato: soma (ou tira) o valor do investimento
     * manual com o nome indicado, criando-o como renda fixa se ainda não existe. Saldo e valor
     * aplicado andam juntos; o usuário pode corrigir o saldo depois (rendimentos).
     *
     * <p>O que o Open Finance já traz do mesmo banco fica de fora, para não contar em dobro.
     *
     * @param deltas nome do investimento -> valor (positivo = aplicação, negativo = resgate)
     */
    @Transactional
    public void applyStatementMovements(UUID userId, Map<String, BigDecimal> deltas) {
        if (deltas.isEmpty()) return;
        List<String> connected = repository.findByUserIdAndSource(userId, InvestmentSource.OPEN_FINANCE).stream()
                .filter(i -> i.getType() == InvestmentType.FIXED_INCOME && i.getInstitution() != null)
                .map(i -> i.getInstitution().toLowerCase(java.util.Locale.ROOT)).distinct().toList();
        for (var e : deltas.entrySet()) {
            String name = e.getKey().length() <= 200 ? e.getKey() : e.getKey().substring(0, 200);
            BigDecimal delta = e.getValue();
            if (coveredByOpenFinance(name, connected)) continue;
            Investment i = repository.findFirstByUserIdAndSourceAndNameIgnoreCase(userId, InvestmentSource.MANUAL, name)
                    .orElse(null);
            if (i == null) {
                if (delta.signum() <= 0) continue; // resgate de algo que o Nummia não conhecia
                i = new Investment();
                i.setUserId(userId);
                i.setSource(InvestmentSource.MANUAL);
                i.setName(name);
                i.setType(InvestmentType.FIXED_INCOME);
                i.setSubtype(subtypeFromName(name));
                int space = name.indexOf(' ');
                i.setInstitution(space > 0 && space < name.length() - 1 ? truncate(name.substring(space + 1), 120) : null);
                i.setBalance(BigDecimal.ZERO);
                i.setInvestedAmount(BigDecimal.ZERO);
                i.setNote("Criado pela importação de extrato");
            }
            i.setBalance(nonNegative(i.getBalance().add(delta)));
            BigDecimal invested = i.getInvestedAmount() == null ? BigDecimal.ZERO : i.getInvestedAmount();
            i.setInvestedAmount(nonNegative(invested.add(delta)));
            repository.save(i);
        }
    }

    /** "RDB Nubank" ou "Caixinha Nu" com o Nubank conectado. Poupança e fundos podem não vir pela conexão. */
    private static boolean coveredByOpenFinance(String name, List<String> connected) {
        int space = name.indexOf(' ');
        if (space < 0 || !List.of("RDB", "CDB", "LCI", "LCA", "Caixinha").contains(name.substring(0, space))) return false;
        String bank = name.substring(space + 1).trim().toLowerCase(java.util.Locale.ROOT);
        return !bank.isEmpty() && connected.stream().anyMatch(c -> c.contains(bank) || bank.contains(c));
    }

    /**
     * Importa uma planilha da B3. A de Posição (uma foto do dia) substitui os investimentos vindos da
     * B3; a de Movimentação alimenta os proventos e o preço médio, sem mexer no saldo.
     */
    @Transactional
    public B3ImportResponse importB3(UUID userId, byte[] file) {
        if (file == null || file.length == 0) throw new BusinessException("Envie a planilha da B3.");
        if (file.length > 5 * 1024 * 1024) throw new BusinessException("A planilha passa de 5 MB.");
        List<B3MovementParser.Movement> movements = B3MovementParser.parse(file);
        if (!movements.isEmpty()) {
            int saved = income.replacePeriod(userId, movements);
            income.fillInvestedAmounts(userId);
            return new B3ImportResponse(0, saved);
        }
        List<B3PositionParser.Position> positions = B3PositionParser.parse(file);
        repository.deleteByUserIdAndSource(userId, InvestmentSource.B3);
        repository.flush();
        for (B3PositionParser.Position p : positions) {
            Investment i = new Investment();
            i.setUserId(userId);
            i.setSource(InvestmentSource.B3);
            i.setName(p.name());
            i.setType(p.type());
            i.setSubtype(p.subtype());
            i.setInstitution(p.institution());
            i.setCode(p.code());
            i.setBalance(p.balance());
            i.setInvestedAmount(p.investedAmount());
            i.setQuantity(p.quantity());
            i.setRateType(p.rateType());
            i.setDueDate(p.dueDate());
            repository.save(i);
        }
        repository.flush();
        income.fillInvestedAmounts(userId);
        return new B3ImportResponse(positions.size(), 0);
    }

    /** Tira da aba tudo o que veio das planilhas da B3, com os proventos (os manuais e do Open Finance ficam). */
    @Transactional
    public void clearB3(UUID userId) {
        repository.deleteByUserIdAndSource(userId, InvestmentSource.B3);
        income.clear(userId);
    }

    /** Tira só a Posição: para quem passou a receber a mesma carteira pelo Open Finance. */
    @Transactional
    public void clearB3Positions(UUID userId) {
        repository.deleteByUserIdAndSource(userId, InvestmentSource.B3);
        repository.flush();
        income.fillInvestedAmounts(userId);
    }

    private static String subtypeFromName(String name) {
        String upper = name.toUpperCase(java.util.Locale.ROOT);
        for (String s : List.of("RDB", "CDB", "LCI", "LCA")) {
            if (upper.startsWith(s + " ")) return s;
        }
        if (upper.startsWith("TESOURO")) return "TREASURY";
        if (upper.startsWith("POUPANÇA") || upper.startsWith("POUPANCA")) return "SAVINGS";
        if (upper.startsWith("CAIXINHA")) return "CDB";
        return null;
    }

    private static BigDecimal nonNegative(BigDecimal v) {
        return v.signum() < 0 ? BigDecimal.ZERO.setScale(2) : v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private void apply(Investment i, InvestmentRequest req) {
        i.setName(req.name().trim());
        i.setType(req.type());
        i.setSubtype(blankToNull(req.subtype()));
        i.setInstitution(blankToNull(req.institution()));
        i.setCode(blankToNull(req.code()));
        i.setQuantity(req.quantity());
        BigDecimal quoted = crypto.value(i);
        if (quoted == null && req.balance() == null) {
            throw new BusinessException(req.type() == InvestmentType.CRYPTO && req.quantity() != null
                    ? "Não encontramos a cotação dessa moeda agora. Confira o código (ex.: BTC) ou informe o saldo em reais."
                    : "Informe o saldo atual.");
        }
        i.setBalance(quoted != null ? quoted : req.balance());
        i.setInvestedAmount(req.investedAmount());
        i.setAnnualRate(req.annualRate());
        i.setRateType(blankToNull(req.rateType()));
        i.setDueDate(req.dueDate());
        i.setNote(blankToNull(req.note()));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
