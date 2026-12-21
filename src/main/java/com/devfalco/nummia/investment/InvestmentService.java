package com.devfalco.nummia.investment;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.investment.dto.InvestmentRequest;
import com.devfalco.nummia.investment.dto.InvestmentResponse;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse.TypeShare;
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
import java.util.UUID;

/** Carteira de investimentos: lançamentos manuais e totais (manuais + Open Finance). */
@Service
@RequiredArgsConstructor
public class InvestmentService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final InvestmentRepository repository;

    @Transactional(readOnly = true)
    public List<InvestmentResponse> list(UUID userId) {
        return repository.findByUserIdOrderByBalanceDesc(userId).stream().map(InvestmentResponse::from).toList();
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
            throw new BusinessException("Este investimento vem do Open Finance e é atualizado pela instituição.");
        }
        return i;
    }

    private static void apply(Investment i, InvestmentRequest req) {
        i.setName(req.name().trim());
        i.setType(req.type());
        i.setSubtype(blankToNull(req.subtype()));
        i.setInstitution(blankToNull(req.institution()));
        i.setCode(blankToNull(req.code()));
        i.setBalance(req.balance());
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
