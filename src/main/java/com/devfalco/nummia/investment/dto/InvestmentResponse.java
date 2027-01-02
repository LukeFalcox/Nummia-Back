package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.Investment;
import com.devfalco.nummia.investment.InvestmentSource;
import com.devfalco.nummia.investment.InvestmentType;
import com.devfalco.nummia.investment.fundamentals.FundData;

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
        Instant updatedAt,
        /** Setor da empresa, como ela informa à CVM (só em ações, na lista da carteira). */
        String sector,
        /** O que o fundo imobiliário tem na carteira, pelo informe da CVM (só na lista). */
        FundData.Type fundType
) {
    public static InvestmentResponse from(Investment i) {
        return from(i, null, null);
    }

    public static InvestmentResponse from(Investment i, String sector, FundData.Type fundType) {
        BigDecimal profit = i.getInvestedAmount() == null ? null : i.getBalance().subtract(i.getInvestedAmount());
        return new InvestmentResponse(i.getId(), i.getSource(), i.getConnectionId(), i.getName(), i.getType(),
                i.getSubtype(), i.getInstitution(), i.getCode(), i.getBalance(), i.getInvestedAmount(), profit,
                i.getQuantity(), i.getAnnualRate(), i.getRateType(), i.getDueDate(), i.getNote(), i.getUpdatedAt(),
                sector, fundType);
    }
}
