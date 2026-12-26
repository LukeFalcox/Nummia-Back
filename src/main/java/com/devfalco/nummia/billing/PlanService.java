package com.devfalco.nummia.billing;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.billing.dto.PlanOverviewResponse.LimitUsage;
import com.devfalco.nummia.billing.dto.PlanOverviewResponse.Usage;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.goal.GoalRepository;
import com.devfalco.nummia.goal.GoalStatus;
import com.devfalco.nummia.household.HouseholdMemberRepository;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;

/** Plano do usuário e limites do plano Grátis. */
@Service
@RequiredArgsConstructor
public class PlanService {

    static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final SubscriptionRepository subscriptions;
    private final UserRepository users;
    private final HouseholdMemberRepository householdMembers;
    private final AccountRepository accounts;
    private final GoalRepository goals;
    private final AssistantUsageRepository assistantUsage;
    private final com.devfalco.nummia.investment.OpenFinanceConnectionRepository openFinanceConnections;
    private final NummiaProperties properties;

    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    @Transactional(readOnly = true)
    public Plan plan(UUID userId) {
        return premiumSource(userId).isPresent() ? Plan.PREMIUM : Plan.FREE;
    }

    /**
     * De onde vem o Premium (vazio = plano Grátis). A assinatura da própria pessoa vem primeiro.
     * Quem participa de uma conta família usa os dados do dono, então o plano que vale é o dele.
     */
    @Transactional(readOnly = true)
    public Optional<PremiumSource> premiumSource(UUID userId) {
        Optional<PremiumSource> own = subscriptionSource(userId);
        if (own.isPresent()) {
            return own;
        }
        Optional<UUID> ownerId = householdMembers.findOwnerIdByMemberId(userId);
        if (ownerId.isPresent()) {
            boolean ownerPremium = subscriptionSource(ownerId.get()).isPresent() || inTrial(ownerId.get());
            return ownerPremium ? Optional.of(PremiumSource.FAMILY) : Optional.empty();
        }
        return inTrial(userId) ? Optional.of(PremiumSource.TRIAL) : Optional.empty();
    }

    private Optional<PremiumSource> subscriptionSource(UUID userId) {
        return subscriptions.findByUserId(userId).filter(s -> s.isPremium(today()))
                .map(s -> s.isLifetime() ? PremiumSource.LIFETIME : PremiumSource.SUBSCRIPTION);
    }

    /** Último dia do teste grátis, mesmo que já tenha passado (vazio = nunca teve). */
    @Transactional(readOnly = true)
    public Optional<LocalDate> trialEndsOn(UUID userId) {
        return users.findById(userId).map(User::getPremiumTrialEndsOn);
    }

    private boolean inTrial(UUID userId) {
        return trialEndsOn(userId).filter(end -> !end.isBefore(today())).isPresent();
    }

    /** Último dia do teste de quem se cadastra hoje (null = teste desligado). */
    public LocalDate newTrialEnd() {
        int days = properties.billing().premiumTrialDays();
        return days == 0 ? null : today().plusDays(days);
    }

    public boolean isPremium(UUID userId) {
        return plan(userId) == Plan.PREMIUM;
    }

    /** Antes de criar (ou reativar) uma conta. */
    public void checkCanAddAccount(UUID userId) {
        int max = properties.billing().freeMaxAccounts();
        if (!isPremium(userId) && accounts.countByUserIdAndArchivedFalse(userId) >= max) {
            throw new PlanLimitException("ACCOUNTS",
                    "O plano Grátis permite até %d contas ativas. Assine o Premium para ter contas ilimitadas."
                            .formatted(max));
        }
    }

    /** Antes de criar (ou reativar) uma meta. */
    public void checkCanAddGoal(UUID userId) {
        int max = properties.billing().freeMaxGoals();
        if (!isPremium(userId) && goals.countByUserIdAndStatus(userId, GoalStatus.ACTIVE) >= max) {
            throw new PlanLimitException("GOALS",
                    "O plano Grátis permite até %d metas ativas. Assine o Premium para ter metas ilimitadas."
                            .formatted(max));
        }
    }

    /** Limite de instituições conectadas pelo Open Finance do plano (null = ilimitado). */
    public Integer maxOpenFinanceConnections(UUID userId) {
        return isPremium(userId) ? null : properties.billing().freeMaxOpenFinanceConnections();
    }

    /** Antes de conectar uma instituição nova pelo Open Finance. */
    public void checkCanConnectOpenFinance(UUID userId) {
        Integer max = maxOpenFinanceConnections(userId);
        if (max != null && openFinanceConnections.countByUserId(userId) >= max) {
            throw new PlanLimitException("OPEN_FINANCE", max == 0
                    ? "Conectar bancos e corretoras pelo Open Finance é um recurso do Premium. Assine para trazer seus investimentos automaticamente."
                    : "O plano Grátis permite %d instituição%s conectada%s. Assine o Premium para conectar sem limite."
                            .formatted(max, max == 1 ? "" : "ões", max == 1 ? "" : "s"));
        }
    }

    /** Registra uma pergunta ao assistente; no plano Grátis, respeita o limite mensal. */
    @Transactional
    public void consumeAssistantQuestion(UUID userId) {
        AssistantUsage.Key key = new AssistantUsage.Key(userId, YearMonth.now(ZONE).toString());
        AssistantUsage usage = assistantUsage.findById(key).orElseGet(() -> new AssistantUsage(key));
        int max = properties.billing().freeMaxAssistantQuestions();
        if (!isPremium(userId) && usage.getQuestions() >= max) {
            throw new PlanLimitException("ASSISTANT_QUESTIONS",
                    "Você usou as %d perguntas do mês ao assistente no plano Grátis. Assine o Premium para perguntar sem limite."
                            .formatted(max));
        }
        usage.setQuestions(usage.getQuestions() + 1);
        assistantUsage.save(usage);
    }

    /** Antes de ler um extrato: no plano Grátis, avisa logo se a cota do mês acabou. */
    @Transactional(readOnly = true)
    public void checkCanImport(UUID userId) {
        int max = properties.billing().freeMaxImports();
        if (!isPremium(userId) && monthlyUsage(userId).getImports() >= max) {
            throw importLimit(max);
        }
    }

    /** Registra uma importação de extrato; no plano Grátis, respeita o limite mensal. */
    @Transactional
    public void consumeImport(UUID userId) {
        AssistantUsage usage = monthlyUsage(userId);
        int max = properties.billing().freeMaxImports();
        if (!isPremium(userId) && usage.getImports() >= max) {
            throw importLimit(max);
        }
        usage.setImports(usage.getImports() + 1);
        assistantUsage.save(usage);
    }

    private AssistantUsage monthlyUsage(UUID userId) {
        AssistantUsage.Key key = new AssistantUsage.Key(userId, YearMonth.now(ZONE).toString());
        return assistantUsage.findById(key).orElseGet(() -> new AssistantUsage(key));
    }

    private static PlanLimitException importLimit(int max) {
        return new PlanLimitException("IMPORTS", max == 0
                ? "Importar extratos é um recurso do Premium. Assine para importar sem limite."
                : "O plano Grátis permite %d %s de extrato por mês. Assine o Premium para importar sem limite."
                        .formatted(max, max == 1 ? "importação" : "importações"));
    }

    @Transactional(readOnly = true)
    public Usage usage(UUID userId) {
        boolean premium = isPremium(userId);
        var billing = properties.billing();
        AssistantUsage month = monthlyUsage(userId);
        return new Usage(
                new LimitUsage(accounts.countByUserIdAndArchivedFalse(userId), premium ? null : billing.freeMaxAccounts()),
                new LimitUsage(goals.countByUserIdAndStatus(userId, GoalStatus.ACTIVE), premium ? null : billing.freeMaxGoals()),
                new LimitUsage(month.getQuestions(), premium ? null : billing.freeMaxAssistantQuestions()),
                new LimitUsage(month.getImports(), premium ? null : billing.freeMaxImports()));
    }
}
