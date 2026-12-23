package com.devfalco.nummia.account.invoice;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.transaction.TransactionRepository;
import com.devfalco.nummia.transaction.dto.TransactionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Faturas do cartão de crédito, a partir dos dias de fechamento e vencimento da conta. */
@Service
@RequiredArgsConstructor
public class CardInvoiceService {

    private final AccountService accounts;
    private final TransactionRepository transactions;

    /** Fatura do mês (do vencimento) com as movimentações; sem mês, a fatura aberta hoje. */
    @Transactional(readOnly = true)
    public InvoiceResponse invoice(UUID userId, UUID accountId, YearMonth month) {
        FinancialAccount card = card(userId, accountId);
        LocalDate today = LocalDate.now();
        InvoicePeriod p = month == null
                ? InvoicePeriod.containing(today, card.getClosingDay(), card.getDueDay())
                : InvoicePeriod.of(month, card.getClosingDay(), card.getDueDay());
        List<TransactionResponse> list = transactions.findForInvoice(userId, accountId, p.start(), p.end()).stream()
                .map(TransactionResponse::from).toList();
        return response(userId, card, p, today, list);
    }

    /** As {@code past} últimas fechadas, a aberta hoje e as seguintes (com as parcelas futuras), só com os totais. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> upcoming(UUID userId, UUID accountId, int count, int past) {
        FinancialAccount card = card(userId, accountId);
        LocalDate today = LocalDate.now();
        YearMonth month = InvoicePeriod.containing(today, card.getClosingDay(), card.getDueDay()).month();
        List<InvoiceResponse> result = new ArrayList<>();
        for (int i = -Math.clamp(past, 0, 12); i < Math.clamp(count, 1, 24); i++) {
            InvoicePeriod p = InvoicePeriod.of(month.plusMonths(i), card.getClosingDay(), card.getDueDay());
            result.add(response(userId, card, p, today, null));
        }
        return result;
    }

    private InvoiceResponse response(UUID userId, FinancialAccount card, InvoicePeriod p, LocalDate today,
                                     List<TransactionResponse> list) {
        InvoiceStatus status = today.isBefore(p.start()) ? InvoiceStatus.FUTURE
                : today.isAfter(p.end()) ? InvoiceStatus.CLOSED : InvoiceStatus.OPEN;
        var total = Money.of(transactions.invoiceTotal(userId, card.getId(), p.start(), p.end()));
        return new InvoiceResponse(p.month(), p.start(), p.end(), p.closingDate(), p.dueDate(), status, total, list);
    }

    private FinancialAccount card(UUID userId, UUID accountId) {
        FinancialAccount a = accounts.get(userId, accountId);
        if (a.getType() != AccountType.CREDIT_CARD) {
            throw new BusinessException("Faturas existem apenas para cartões de crédito.");
        }
        return a;
    }
}
