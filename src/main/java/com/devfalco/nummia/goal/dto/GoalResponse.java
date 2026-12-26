package com.devfalco.nummia.goal.dto;

import com.devfalco.nummia.goal.GoalStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record GoalResponse(
        UUID id,
        String name,
        String description,
        BigDecimal targetAmount,
        BigDecimal currentAmount,
        BigDecimal remainingAmount,
        BigDecimal progressPercentage,
        LocalDate deadline,
        Long monthsRemaining,
        /* Valor mensal necessário para atingir a meta no prazo. */
        BigDecimal monthlyAmountNeeded,
        GoalStatus status,
        String icon,
        String color,
        /** Aporte automático: valor, dia do mês e a data do próximo. */
        BigDecimal autoAmount,
        Integer autoDay,
        LocalDate nextAutoDate,
        boolean linkedToInvestments,
        BigDecimal passiveIncomeTarget,
        /** Média mensal de proventos hoje (null se a Movimentação da B3 não foi importada). */
        BigDecimal passiveIncome
) {
}
