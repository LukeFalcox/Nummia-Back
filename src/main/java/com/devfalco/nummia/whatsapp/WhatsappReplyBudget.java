package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.config.NummiaProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.UUID;

/**
 * Cota mensal de respostas. A Meta cobra a partir da 1.001ª resposta do mês; o teto daqui fica
 * abaixo disso, então o recurso não gera custo. Receber mensagens é sempre grátis.
 */
@Component
@RequiredArgsConstructor
class WhatsappReplyBudget {

    /** Número que não está conectado recebe poucas respostas, para ninguém esvaziar a cota. */
    static final int MAX_FOR_UNKNOWN = 3;

    private final WhatsappUsageRepository usage;
    private final NummiaProperties properties;

    /** Quantas respostas restam depois desta, ou -1 se esta já não pode ser enviada. */
    @Transactional
    public int take(String sender, boolean known) {
        String month = month();
        if (usage.totalReplies(month) >= properties.whatsapp().maxRepliesPerMonth()) return -1;
        int max = known ? properties.whatsapp().maxRepliesPerUserPerMonth() : MAX_FOR_UNKNOWN;
        var key = new WhatsappUsage.Key(month, sender);
        WhatsappUsage row = usage.findById(key).orElseGet(() -> new WhatsappUsage(key));
        if (row.getReplies() >= max) return -1;
        row.setReplies(row.getReplies() + 1);
        usage.save(row);
        return max - row.getReplies();
    }

    @Transactional(readOnly = true)
    public boolean available(UUID userId) {
        String month = month();
        int used = usage.findById(new WhatsappUsage.Key(month, userId.toString())).map(WhatsappUsage::getReplies).orElse(0);
        return used < properties.whatsapp().maxRepliesPerUserPerMonth()
                && usage.totalReplies(month) < properties.whatsapp().maxRepliesPerMonth();
    }

    static String month() {
        return YearMonth.from(PlanService.today()).toString();
    }
}
