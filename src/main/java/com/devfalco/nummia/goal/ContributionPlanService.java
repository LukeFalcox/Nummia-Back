package com.devfalco.nummia.goal;

import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.goal.dto.ContributionPlanRequest;
import com.devfalco.nummia.goal.dto.ContributionPlanResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ContributionPlanService {

    private static final int FIRST_YEAR = 2000;
    private static final int LAST_YEAR = 2100;

    private final ContributionPlanRepository repository;

    @Transactional(readOnly = true)
    public List<ContributionPlanResponse> list(UUID userId) {
        return repository.findByUserIdOrderByMonth(userId).stream().map(ContributionPlanResponse::from).toList();
    }

    /** Cria ou substitui o plano do mês. */
    @Transactional
    public ContributionPlanResponse save(UUID userId, YearMonth month, ContributionPlanRequest req) {
        if (month.getYear() < FIRST_YEAR || month.getYear() > LAST_YEAR) {
            throw new BusinessException("Escolha um mês entre %d e %d.".formatted(FIRST_YEAR, LAST_YEAR));
        }
        ContributionPlan plan = repository.findByUserIdAndMonth(userId, month.atDay(1)).orElseGet(() -> {
            ContributionPlan created = new ContributionPlan();
            created.setUserId(userId);
            created.setMonth(month.atDay(1));
            return created;
        });
        plan.setTotalAmount(Money.of(req.totalAmount()));
        plan.setNote(req.note() == null || req.note().isBlank() ? null : req.note().trim());
        plan.getItems().clear();
        req.items().forEach(i -> plan.getItems().add(new ContributionPlan.Item(i.name().trim(), Money.of(i.amount()),
                i.annualRate(), i.investedAmount() == null ? null : Money.of(i.investedAmount()))));
        return ContributionPlanResponse.from(repository.save(plan));
    }
}
