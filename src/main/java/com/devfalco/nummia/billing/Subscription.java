package com.devfalco.nummia.billing;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "subscriptions")
@Getter
@Setter
@NoArgsConstructor
public class Subscription extends BaseEntity {

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(nullable = false, length = 20)
    private String provider = "ASAAS";

    @Column(name = "provider_customer_id", length = 100)
    private String providerCustomerId;

    @Column(name = "provider_subscription_id", length = 100)
    private String providerSubscriptionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", length = 10)
    private BillingCycle billingCycle;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SubscriptionStatus status = SubscriptionStatus.PENDING;

    /** Último dia coberto por pagamento confirmado. */
    @Column(name = "current_period_end")
    private LocalDate currentPeriodEnd;

    /** Fatura em aberto no Asaas (Pix, boleto ou cartão), se houver. */
    @Column(name = "pending_invoice_url", length = 500)
    private String pendingInvoiceUrl;

    @Column(name = "canceled_at")
    private Instant canceledAt;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    /** Premium de cortesia, sem data para acabar (linha criada à mão, com o fim em 9999). */
    public boolean isLifetime() {
        return currentPeriodEnd != null && currentPeriodEnd.getYear() >= 9000;
    }

    public boolean isPremium(LocalDate today) {
        return currentPeriodEnd != null && !currentPeriodEnd.isBefore(today);
    }
}
