package com.devfalco.nummia.whatsapp;

import com.devfalco.nummia.account.AccountService;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.whatsapp.dto.LinkCodeResponse;
import com.devfalco.nummia.whatsapp.dto.WhatsappStatusResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Liga um WhatsApp a uma conta do Nummia. A pessoa gera um código logada e o envia do próprio
 * WhatsApp: isso prova que o número é dela, sem digitar telefone nem receber SMS.
 */
@Service
@RequiredArgsConstructor
public class WhatsappLinkService {

    static final Duration CODE_TTL = Duration.ofMinutes(15);
    static final int CODE_LENGTH = 8;
    /** Sem 0/O e 1/I/L, que se confundem. */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final WhatsappLinkRepository links;
    private final WhatsappReplyBudget replies;
    private final AccountService accounts;
    private final AuditService audit;
    private final NummiaProperties properties;

    @Transactional(readOnly = true)
    public WhatsappStatusResponse status(UUID userId) {
        if (!properties.whatsapp().enabled()) {
            return new WhatsappStatusResponse(false, false, null, null, false);
        }
        WhatsappLink link = links.findByUserId(userId).filter(WhatsappLink::isConnected).orElse(null);
        return new WhatsappStatusResponse(true, link != null, link == null ? null : mask(link.getPhone()),
                link == null ? null : link.getDefaultAccountId(), replies.available(userId));
    }

    @Transactional
    public LinkCodeResponse createCode(UUID userId) {
        requireEnabled();
        String code = newCode();
        WhatsappLink link = links.findByUserId(userId).orElseGet(WhatsappLink::new);
        link.setUserId(userId);
        link.setCodeHash(TokenHasher.sha256(code));
        link.setCodeExpiresAt(Instant.now().plus(CODE_TTL));
        links.save(link);
        String message = "conectar " + code;
        String url = "https://wa.me/" + properties.whatsapp().number().replaceAll("\\D", "") + "?text="
                + URLEncoder.encode(message, StandardCharsets.UTF_8).replace("+", "%20");
        return new LinkCodeResponse(message, url, link.getCodeExpiresAt());
    }

    @Transactional
    public void setDefaultAccount(UUID userId, UUID dataOwnerId, UUID accountId) {
        WhatsappLink link = links.findByUserId(userId).filter(WhatsappLink::isConnected)
                .orElseThrow(() -> new BusinessException("Conecte o seu WhatsApp primeiro."));
        if (accountId != null) accounts.get(dataOwnerId, accountId);
        link.setDefaultAccountId(accountId);
    }

    @Transactional
    public void disconnect(UUID userId) {
        links.findByUserId(userId).ifPresent(link -> {
            links.delete(link);
            audit.log(userId, "WHATSAPP_DISCONNECTED");
        });
    }

    /** Conecta quem enviou o código. Vazio se o código não existe ou venceu. */
    @Transactional
    public Optional<WhatsappLink> connect(String code, String phone, String metaUserId) {
        WhatsappLink link = links.findByCodeHash(TokenHasher.sha256(code.toUpperCase(Locale.ROOT)))
                .filter(l -> l.getCodeExpiresAt() != null && l.getCodeExpiresAt().isAfter(Instant.now()))
                .orElse(null);
        if (link == null) return Optional.empty();
        // o mesmo WhatsApp só fica em uma conta: a mais recente vale
        if (phone != null) links.findByPhone(phone).ifPresent(other -> dropOther(other, link));
        if (metaUserId != null) links.findByMetaUserId(metaUserId).ifPresent(other -> dropOther(other, link));
        link.setPhone(phone);
        link.setMetaUserId(metaUserId);
        link.setCodeHash(null);
        link.setCodeExpiresAt(null);
        audit.log(link.getUserId(), "WHATSAPP_CONNECTED");
        return Optional.of(link);
    }

    /** Conta ligada a quem enviou a mensagem. */
    @Transactional
    public Optional<WhatsappLink> findSender(String phone, String metaUserId) {
        if (metaUserId != null) {
            var byId = links.findByMetaUserId(metaUserId);
            if (byId.isPresent()) return byId;
        }
        if (phone == null) return Optional.empty();
        WhatsappLink link = links.findByPhone(phone).orElse(null);
        if (link == null) return Optional.empty();
        if (metaUserId != null) {
            // Mesmo telefone com outro id: o número pode ter mudado de dono. Precisa conectar de novo.
            if (link.getMetaUserId() != null) return Optional.empty();
            link.setMetaUserId(metaUserId);
        }
        return Optional.of(link);
    }

    private void dropOther(WhatsappLink other, WhatsappLink keep) {
        if (other.getId().equals(keep.getId())) return;
        links.delete(other);
        links.flush(); // libera o número antes do UPDATE (o Hibernate deixaria o DELETE por último)
    }

    private void requireEnabled() {
        if (!properties.whatsapp().enabled()) {
            throw new BusinessException("O lançamento pelo WhatsApp ainda não está disponível.");
        }
    }

    private static String newCode() {
        StringBuilder sb = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return sb.toString();
    }

    private static String mask(String phone) {
        return phone == null || phone.length() < 4 ? null : "•••• " + phone.substring(phone.length() - 4);
    }
}
