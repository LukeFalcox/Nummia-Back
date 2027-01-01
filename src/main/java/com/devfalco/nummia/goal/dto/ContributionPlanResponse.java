package com.devfalco.nummia.goal.dto;

import com.devfalco.nummia.goal.ContributionPlan;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

public record ContributionPlanResponse(String month, BigDecimal totalAmount, String note, List<Item> items) {

    public record Item(String name, BigDecimal amount, BigDecimal annualRate, BigDecimal investedAmount) {
    }

    public static ContributionPlanResponse from(ContributionPlan p) {
        return new ContributionPlanResponse(YearMonth.from(p.getMonth()).toString(), p.getTotalAmount(), p.getNote(),
                p.getItems().stream()
                        .map(i -> new Item(i.getName(), i.getAmount(), i.getAnnualRate(), i.getInvestedAmount()))
                        .toList());
    }
}
