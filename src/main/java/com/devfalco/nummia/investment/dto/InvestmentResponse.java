package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.Investment;
import com.devfalco.nummia.investment.InvestmentSource;
import com.devfalco.nummia.investment.InvestmentType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record InvestmentResponse(
        UUID id,
        InvestmentSource source,
        UUID connectionId,
        String name,
        InvestmentType type,
        String subtype,
        String institution,
        String code,
        BigDecimal balance,
        BigDecimal investedAmount,
        /** Saldo menos o aplicado (null se o aplicado não é conhecido). */
        BigDecimal profit,
        BigDecimal quantity,
        BigDecimal annualRate,
        String rateType,
        LocalDate dueDate,
        String note,
        Instant updatedAt
) {
    public static InvestmentResponse from(Investment i) {
        BigDecimal profit = i.getInvestedAmount() == null ? null : i.getBalance().subtract(i.getInvestedAmount());
        return new InvestmentResponse(i.getId(), i.getSource(), i.getConnectionId(), i.getName(), i.getType(),
                i.getSubtype(), i.getInstitution(), i.getCode(), i.getBalance(), i.getInvestedAmount(), profit,
                i.getQuantity(), i.getAnnualRate(), i.getRateType(), i.getDueDate(), i.getNote(), i.getUpdatedAt());
    }
}
