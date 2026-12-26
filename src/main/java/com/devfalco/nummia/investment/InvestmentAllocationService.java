package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.dto.InvestmentAllocation;
import com.devfalco.nummia.investment.dto.InvestmentAllocation.Holding;
import com.devfalco.nummia.investment.dto.InvestmentAllocation.Share;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Divisão atual da carteira por classe e a divisão que a pessoa escolheu. */
@Service
@RequiredArgsConstructor
public class InvestmentAllocationService {

    private final InvestmentRepository investments;
    private final InvestmentTargetRepository targets;
    private final InvestmentService service;

    @Transactional(readOnly = true)
    public InvestmentAllocation get(UUID userId) {
        Map<AssetClass, BigDecimal> target = new EnumMap<>(AssetClass.class);
        targets.findByUserId(userId).forEach(t -> target.put(t.getAssetClass(), t.getPercent()));
        boolean joinVariable = target.containsKey(AssetClass.VARIABLE);

        InvestmentSummaryResponse summary = service.summary(userId);
        Map<AssetClass, BigDecimal> balances = new EnumMap<>(AssetClass.class);
        target.keySet().forEach(c -> balances.put(c, BigDecimal.ZERO));
        Holding largest = null;
        for (Investment i : investments.findByUserIdOrderByBalanceDesc(userId)) {
            AssetClass c = AssetClass.of(i);
            if (largest == null && c != AssetClass.FIXED_INCOME) {
                largest = new Holding(i.getName(), percent(i.getBalance(), summary.totalBalance()));
            }
            if (joinVariable && (c == AssetClass.REAL_ESTATE || c == AssetClass.STOCKS)) c = AssetClass.VARIABLE;
            balances.merge(c, i.getBalance(), BigDecimal::add);
        }
        List<Share> shares = balances.entrySet().stream()
                .filter(e -> e.getValue().signum() > 0 || target.containsKey(e.getKey()))
                .map(e -> new Share(e.getKey(), e.getValue(), percent(e.getValue(), summary.totalBalance()),
                        target.isEmpty() ? null : target.getOrDefault(e.getKey(), BigDecimal.ZERO)))
                .sorted(Comparator.comparing(Share::balance).reversed())
                .toList();
        return new InvestmentAllocation(summary.totalBalance(), summary.profit(), summary.profitPercent(),
                !target.isEmpty(), shares, largest);
    }

    /** Troca a divisão escolhida. Um mapa vazio apaga a divisão. */
    @Transactional
    public void replaceTargets(UUID userId, Map<AssetClass, BigDecimal> percents) {
        targets.deleteByUserId(userId);
        targets.flush();
        percents.forEach((assetClass, percent) -> {
            InvestmentTarget t = new InvestmentTarget();
            t.setUserId(userId);
            t.setAssetClass(assetClass);
            t.setPercent(percent);
            targets.save(t);
        });
    }

    private static BigDecimal percent(BigDecimal part, BigDecimal total) {
        return total.signum() == 0 ? BigDecimal.ZERO
                : part.multiply(BigDecimal.valueOf(100)).divide(total, 2, RoundingMode.HALF_UP);
    }
}
