package com.devfalco.nummia.goal;

import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.goal.dto.ContributionRequest;
import com.devfalco.nummia.goal.dto.ContributionResponse;
import com.devfalco.nummia.goal.dto.GoalRequest;
import com.devfalco.nummia.goal.dto.GoalResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GoalService {

    private final GoalRepository repository;
    private final GoalContributionRepository contributions;
    private final com.devfalco.nummia.billing.PlanService plans;
    private final ApplicationEventPublisher events;
    private final com.devfalco.nummia.notification.NotificationService notifications;

    @Transactional(readOnly = true)
    public List<GoalResponse> list(UUID userId, GoalStatus status) {
        List<Goal> goals = status == null
                ? repository.findByUserIdOrderByCreatedAtDesc(userId)
                : repository.findByUserIdAndStatusOrderByDeadlineAsc(userId, status);
        return goals.stream().map(GoalService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public GoalResponse find(UUID userId, UUID id) {
        return toResponse(get(userId, id));
    }

    @Transactional
    public GoalResponse create(UUID userId, GoalRequest req) {
        validateDeadline(req.deadline());
        plans.checkCanAddGoal(userId);
        Goal g = new Goal();
        g.setUserId(userId);
        apply(g, req);
        g.setCurrentAmount(Money.of(req.initialAmount()));
        updateCompletion(g);
        applyAuto(g, req, LocalDate.now());
        repository.save(g);
        if (g.getCurrentAmount().signum() > 0) {
            addContribution(g, g.getCurrentAmount(), LocalDate.now(), "Valor inicial");
        }
        return toResponse(g);
    }

    @Transactional
    public GoalResponse update(UUID userId, UUID id, GoalRequest req) {
        Goal g = get(userId, id);
        if (g.getStatus() != GoalStatus.ACTIVE && req.status() == GoalStatus.ACTIVE) {
            plans.checkCanAddGoal(userId); // reativar uma meta conta como uma meta nova
        }
        apply(g, req);
        if (req.status() != null) g.setStatus(req.status());
        if (g.getStatus() != GoalStatus.CANCELLED) updateCompletion(g);
        applyAuto(g, req, LocalDate.now());
        return toResponse(g);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        repository.delete(get(userId, id));
    }

    @Transactional
    public GoalResponse contribute(UUID userId, UUID id, ContributionRequest req) {
        Goal g = get(userId, id);
        if (g.getStatus() == GoalStatus.CANCELLED) {
            throw new BusinessException("Não é possível movimentar uma meta cancelada.");
        }
        if (req.amount().signum() == 0) {
            throw new BusinessException("O valor do aporte não pode ser zero.");
        }
        BigDecimal newAmount = g.getCurrentAmount().add(req.amount());
        if (newAmount.signum() < 0) {
            throw new BusinessException("O resgate é maior que o valor acumulado na meta.");
        }
        g.setCurrentAmount(Money.of(newAmount));
        updateCompletion(g);
        addContribution(g, Money.of(req.amount()), req.date() != null ? req.date() : LocalDate.now(), req.note());
        events.publishEvent(new GoalProgressEvent(userId, g.getId()));
        return toResponse(g);
    }

    @Transactional(readOnly = true)
    public List<ContributionResponse> contributions(UUID userId, UUID id) {
        Goal g = get(userId, id);
        return contributions.findByGoalIdOrderByDateDescCreatedAtDesc(g.getId()).stream()
                .map(ContributionResponse::from).toList();
    }

    public Goal get(UUID userId, UUID id) {
        return repository.findByIdAndUserId(id, userId).orElseThrow(() -> NotFoundException.of("Meta"));
    }

    public static GoalResponse toResponse(Goal g) {
        BigDecimal remaining = g.getTargetAmount().subtract(g.getCurrentAmount()).max(BigDecimal.ZERO);
        Long months = null;
        BigDecimal monthly = null;
        if (g.getDeadline() != null && g.getStatus() == GoalStatus.ACTIVE) {
            months = Math.max(0, ChronoUnit.MONTHS.between(YearMonth.now(), YearMonth.from(g.getDeadline())));
            long divisor = Math.max(1, months);
            monthly = remaining.divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_EVEN);
        }
        return new GoalResponse(g.getId(), g.getName(), g.getDescription(), g.getTargetAmount(), g.getCurrentAmount(),
                Money.of(remaining), Money.percentage(g.getCurrentAmount(), g.getTargetAmount()), g.getDeadline(),
                months, monthly, g.getStatus(), g.getIcon(), g.getColor(), g.getAutoAmount(), g.getAutoDay(),
                g.getNextAutoDate());
    }

    private void addContribution(Goal g, BigDecimal amount, LocalDate date, String note) {
        GoalContribution c = new GoalContribution();
        c.setGoalId(g.getId());
        c.setAmount(amount);
        c.setDate(date);
        c.setNote(note);
        c.setCreatedAt(Instant.now());
        contributions.save(c);
    }

    /**
     * Liga, muda ou desliga o aporte automático. O primeiro aporte é no dia escolhido deste mês, se
     * ainda não passou, ou do próximo. Mudar só o valor mantém a data já agendada.
     */
    private static void applyAuto(Goal g, GoalRequest req, LocalDate today) {
        boolean on = req.autoAmount() != null && req.autoAmount().signum() > 0 && g.getStatus() == GoalStatus.ACTIVE;
        if (!on) {
            g.setAutoAmount(null);
            g.setAutoDay(null);
            g.setNextAutoDate(null);
            return;
        }
        int day = req.autoDay() != null ? req.autoDay() : today.getDayOfMonth();
        boolean sameSchedule = g.getNextAutoDate() != null && Integer.valueOf(day).equals(g.getAutoDay());
        g.setAutoAmount(Money.of(req.autoAmount()));
        g.setAutoDay(day);
        if (!sameSchedule) {
            g.setNextAutoDate(firstAutoDate(today, day));
        }
    }

    static LocalDate firstAutoDate(LocalDate today, int day) {
        YearMonth month = YearMonth.from(today);
        LocalDate thisMonth = month.atDay(Math.min(day, month.lengthOfMonth()));
        return thisMonth.isBefore(today) ? com.devfalco.nummia.transaction.Recurrence.next(thisMonth, day) : thisMonth;
    }

    /**
     * Faz os aportes automáticos vencidos de uma meta (no máximo 12, se a API ficou parada), sem
     * passar do valor que falta. Ao completar a meta, o aporte automático é desligado.
     */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public int runAutoContributions(UUID goalId, LocalDate today) {
        Goal g = repository.findById(goalId).orElse(null);
        if (g == null || g.getNextAutoDate() == null || g.getAutoAmount() == null) return 0;
        int made = 0;
        BigDecimal saved = BigDecimal.ZERO;
        while (g.getNextAutoDate() != null && !g.getNextAutoDate().isAfter(today) && made < 12) {
            if (g.getStatus() != GoalStatus.ACTIVE) {
                g.setNextAutoDate(null);
                break;
            }
            BigDecimal remaining = g.getTargetAmount().subtract(g.getCurrentAmount());
            BigDecimal amount = Money.of(g.getAutoAmount().min(remaining));
            if (amount.signum() > 0) {
                g.setCurrentAmount(Money.of(g.getCurrentAmount().add(amount)));
                addContribution(g, amount, g.getNextAutoDate(), "Aporte automático");
                saved = saved.add(amount);
                made++;
            }
            updateCompletion(g);
            g.setNextAutoDate(g.getStatus() == GoalStatus.ACTIVE
                    ? com.devfalco.nummia.transaction.Recurrence.next(g.getNextAutoDate(), g.getAutoDay())
                    : null);
        }
        if (made > 0) {
            events.publishEvent(new GoalProgressEvent(g.getUserId(), g.getId()));
            notifications.notify(g.getUserId(), com.devfalco.nummia.notification.NotificationType.GOAL_AUTO_CONTRIBUTION,
                    com.devfalco.nummia.notification.Severity.SUCCESS,
                    "Aporte automático: " + g.getName(),
                    "Guardamos R$ %s na meta \"%s\". Agora ela está com R$ %s de R$ %s."
                            .formatted(Money.of(saved), g.getName(), g.getCurrentAmount(), g.getTargetAmount()),
                    "goal-auto:" + g.getId() + ":" + today);
        }
        return made;
    }

    private static void updateCompletion(Goal g) {
        if (g.getCurrentAmount().compareTo(g.getTargetAmount()) >= 0) {
            g.setStatus(GoalStatus.COMPLETED);
        } else if (g.getStatus() == GoalStatus.COMPLETED) {
            g.setStatus(GoalStatus.ACTIVE);
        }
    }

    private static void validateDeadline(LocalDate deadline) {
        if (deadline != null && deadline.isBefore(LocalDate.now())) {
            throw new BusinessException("O prazo da meta não pode estar no passado.");
        }
    }

    private static void apply(Goal g, GoalRequest req) {
        g.setName(req.name().trim());
        g.setDescription(req.description());
        g.setTargetAmount(Money.of(req.targetAmount()));
        g.setDeadline(req.deadline());
        g.setIcon(req.icon());
        g.setColor(req.color());
    }
}
