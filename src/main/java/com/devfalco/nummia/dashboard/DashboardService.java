package com.devfalco.nummia.dashboard;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.analysis.AnalysisService;
import com.devfalco.nummia.budget.BudgetService;
import com.devfalco.nummia.common.Periods;
import com.devfalco.nummia.dashboard.dto.DashboardResponse;
import com.devfalco.nummia.goal.GoalService;
import com.devfalco.nummia.goal.GoalStatus;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.notification.NotificationService;
import com.devfalco.nummia.transaction.TransactionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final AnalysisService analysis;
    private final AccountService accounts;
    private final BudgetService budgets;
    private final GoalService goals;
    private final TransactionService transactions;
    private final NotificationService notifications;

    /** Resumo, contas e movimentações são da pessoa filtrada; orçamentos e metas são sempre da casa toda. */
    @Transactional(readOnly = true)
    public DashboardResponse build(UUID userId, YearMonth month, PersonFilter who) {
        YearMonth m = Periods.orCurrent(month);
        return new DashboardResponse(
                analysis.summary(userId, m, who),
                analysis.evolution(userId, m, 6, who),
                accounts.list(userId, false, who),
                budgets.list(userId, m),
                goals.list(userId, GoalStatus.ACTIVE),
                transactions.recent(userId, m, 5, who),
                notifications.unreadCount(userId, userId));
    }
}
