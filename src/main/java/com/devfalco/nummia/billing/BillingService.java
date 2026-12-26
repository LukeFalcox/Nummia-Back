package com.devfalco.nummia.billing;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.billing.asaas.AsaasClient;
import com.devfalco.nummia.billing.dto.CheckoutResponse;
import com.devfalco.nummia.billing.dto.PlanOverviewResponse;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.ConflictException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Assinatura do Premium no Asaas. O Asaas é a fonte da verdade: depois de qualquer mudança
 * (webhook ou consulta do usuário), {@link #sync} relê as cobranças da assinatura e recalcula
 * até quando o acesso está pago. Assim o fluxo funciona mesmo se um webhook se perder.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BillingService {

    /** Intervalo mínimo entre consultas ao Asaas disparadas pela tela de planos. */
    static final Duration SYNC_INTERVAL = Duration.ofSeconds(15);

    private final SubscriptionRepository subscriptions;
    private final UserRepository users;
    private final AsaasClient asaas;
    private final PlanService plans;
    private final AuditService audit;
    private final NummiaProperties properties;

    @Transactional
    public PlanOverviewResponse overview(UUID userId) {
        Optional<Subscription> sub = subscriptions.findByUserId(userId);
        sub.filter(this::needsSync).ifPresent(this::trySync);
        var billing = properties.billing();
        PlanOverviewResponse.SubscriptionInfo info = sub
                .filter(s -> s.getProviderSubscriptionId() != null)
                .map(s -> new PlanOverviewResponse.SubscriptionInfo(s.getStatus(), s.getBillingCycle(),
                        s.getCurrentPeriodEnd(), s.getPendingInvoiceUrl()))
                .orElse(null);
        PremiumSource source = plans.premiumSource(userId).orElse(null);
        LocalDate trialEndsOn = plans.trialEndsOn(userId).orElse(null);
        return new PlanOverviewResponse(source == null ? Plan.FREE : Plan.PREMIUM, source, trialEndsOn, info, plans.usage(userId),
                new PlanOverviewResponse.Prices(billing.monthlyPrice(), billing.yearlyPrice()),
                new PlanOverviewResponse.FreeLimits(billing.freeMaxAccounts(), billing.freeMaxGoals(),
                        billing.freeMaxAssistantQuestions(), billing.freeMaxImports()),
                asaas.enabled());
    }

    /** Cria a assinatura no Asaas e devolve a fatura para o usuário pagar. */
    @Transactional
    public CheckoutResponse checkout(UUID userId, BillingCycle cycle, String cpfCnpj) {
        if (!asaas.enabled()) {
            throw new BusinessException("Pagamentos ainda não estão disponíveis. Tente novamente mais tarde.");
        }
        if (!CpfCnpj.isValid(cpfCnpj)) {
            throw new BusinessException("CPF ou CNPJ inválido.");
        }
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("Usuário não encontrado."));
        Subscription sub = subscriptions.findByUserId(userId).orElseGet(() -> {
            Subscription s = new Subscription();
            s.setUserId(userId);
            return s;
        });
        LocalDate today = PlanService.today();
        boolean renewing = sub.getStatus() == SubscriptionStatus.ACTIVE || sub.getStatus() == SubscriptionStatus.OVERDUE;
        if (sub.getProviderSubscriptionId() != null && renewing) {
            throw new ConflictException("Você já tem uma assinatura Premium ativa.");
        }
        // Tentativa anterior não paga (ou troca de mensal/anual): substitui a assinatura pendente.
        if (sub.getProviderSubscriptionId() != null && sub.getStatus() == SubscriptionStatus.PENDING) {
            asaas.cancelSubscription(sub.getProviderSubscriptionId());
        }
        if (sub.getProviderCustomerId() == null) {
            sub.setProviderCustomerId(asaas.createCustomer(user.getName(), user.getEmail(),
                    CpfCnpj.digits(cpfCnpj), userId.toString()));
        }
        // Se ainda há período pago (assinatura cancelada) ou teste grátis, a cobrança vence quando
        // ele acabar: quem assina antes não perde os dias que faltam.
        LocalDate firstDue = sub.isPremium(today) ? sub.getCurrentPeriodEnd()
                : plans.trialEndsOn(userId).filter(end -> end.isAfter(today)).orElse(today);
        BigDecimal price = cycle == BillingCycle.MONTHLY
                ? properties.billing().monthlyPrice() : properties.billing().yearlyPrice();
        String description = cycle == BillingCycle.MONTHLY ? "Nummia Premium - mensal" : "Nummia Premium - anual";
        sub.setProviderSubscriptionId(asaas.createSubscription(sub.getProviderCustomerId(), cycle, price,
                firstDue, description, userId.toString()));
        sub.setBillingCycle(cycle);
        sub.setStatus(SubscriptionStatus.PENDING);
        sub.setCanceledAt(null);
        sub.setPendingInvoiceUrl(null);
        subscriptions.save(sub);
        sync(sub);
        audit.log(userId, "SUBSCRIPTION_CHECKOUT");
        if (sub.getPendingInvoiceUrl() == null) {
            throw new BusinessException("A cobrança foi criada, mas a fatura ainda não ficou pronta. Atualize a página em instantes.");
        }
        return new CheckoutResponse(sub.getPendingInvoiceUrl());
    }

    /** Cancela a renovação. O Premium continua até o fim do período já pago. */
    @Transactional
    public void cancel(UUID userId) {
        Subscription sub = subscriptions.findByUserId(userId)
                .filter(s -> s.getProviderSubscriptionId() != null && s.getStatus() != SubscriptionStatus.CANCELED)
                .orElseThrow(() -> new BusinessException("Você não tem uma assinatura ativa."));
        asaas.cancelSubscription(sub.getProviderSubscriptionId());
        sub.setStatus(SubscriptionStatus.CANCELED);
        sub.setCanceledAt(Instant.now());
        sub.setPendingInvoiceUrl(null);
        audit.log(userId, "SUBSCRIPTION_CANCELED");
    }

    /** Antes de excluir a conta: para de cobrar no Asaas. Falhas não impedem a exclusão. */
    @Transactional
    public void cancelOnAccountDeletion(UUID userId) {
        subscriptions.findByUserId(userId)
                .filter(s -> s.getProviderSubscriptionId() != null && s.getStatus() != SubscriptionStatus.CANCELED)
                .ifPresent(s -> {
                    try {
                        asaas.cancelSubscription(s.getProviderSubscriptionId());
                    } catch (RuntimeException e) {
                        log.error("Falha ao cancelar a assinatura {} no Asaas ao excluir a conta {}: {}",
                                s.getProviderSubscriptionId(), userId, e.getMessage());
                    }
                });
    }

    /** Evento do webhook do Asaas: relê a assinatura envolvida. */
    @Transactional
    public void handleWebhookEvent(String event, String providerSubscriptionId) {
        if (providerSubscriptionId == null) {
            return;
        }
        subscriptions.findByProviderSubscriptionId(providerSubscriptionId).ifPresentOrElse(sub -> {
            log.info("Webhook Asaas {} para a assinatura {}", event, providerSubscriptionId);
            sync(sub);
        }, () -> log.info("Webhook Asaas {} ignorado: assinatura {} desconhecida", event, providerSubscriptionId));
    }

    /** Recalcula status e período pago a partir das cobranças no Asaas. */
    void sync(Subscription sub) {
        List<AsaasClient.Payment> payments = asaas.subscriptionPayments(sub.getProviderSubscriptionId());
        LocalDate today = PlanService.today();
        BillingCycle cycle = sub.getBillingCycle();

        LocalDate paidUntil = payments.stream()
                .filter(AsaasClient.Payment::isPaid)
                .map(p -> cycle.periodEnd(p.dueDate()))
                .max(Comparator.naturalOrder())
                .orElse(null);
        // Pagamentos antigos (de uma assinatura anterior) não podem reduzir o período já pago.
        if (paidUntil != null && (sub.getCurrentPeriodEnd() == null || paidUntil.isAfter(sub.getCurrentPeriodEnd()))) {
            sub.setCurrentPeriodEnd(paidUntil);
        }
        boolean refunded = payments.stream().anyMatch(p -> p.status() != null
                && (p.status().startsWith("REFUND") || p.status().startsWith("CHARGEBACK")));
        if (refunded && payments.stream().noneMatch(AsaasClient.Payment::isPaid)) {
            sub.setCurrentPeriodEnd(today.minusDays(1));
        }

        Optional<AsaasClient.Payment> open = payments.stream()
                .filter(AsaasClient.Payment::isOpen)
                .min(Comparator.comparing(AsaasClient.Payment::dueDate));
        sub.setPendingInvoiceUrl(open.map(AsaasClient.Payment::invoiceUrl).orElse(null));

        if (sub.getStatus() != SubscriptionStatus.CANCELED) {
            boolean overdue = open.filter(p -> "OVERDUE".equals(p.status())).isPresent();
            if (overdue) {
                sub.setStatus(SubscriptionStatus.OVERDUE);
            } else if (sub.isPremium(today)) {
                sub.setStatus(SubscriptionStatus.ACTIVE);
            } else if (paidUntil == null) {
                sub.setStatus(SubscriptionStatus.PENDING);
            } else {
                sub.setStatus(SubscriptionStatus.OVERDUE);
            }
        }
        sub.setLastSyncedAt(Instant.now());
    }

    private boolean needsSync(Subscription sub) {
        if (sub.getProviderSubscriptionId() == null || !asaas.enabled()
                || sub.getStatus() == SubscriptionStatus.CANCELED) {
            return false;
        }
        boolean recent = sub.getLastSyncedAt() != null
                && sub.getLastSyncedAt().isAfter(Instant.now().minus(SYNC_INTERVAL));
        boolean unsettled = sub.getStatus() == SubscriptionStatus.PENDING || sub.getStatus() == SubscriptionStatus.OVERDUE
                || !sub.isPremium(PlanService.today());
        return unsettled && !recent;
    }

    private void trySync(Subscription sub) {
        try {
            sync(sub);
        } catch (RuntimeException e) {
            log.warn("Não foi possível sincronizar a assinatura {}: {}", sub.getProviderSubscriptionId(), e.getMessage());
        }
    }
}
