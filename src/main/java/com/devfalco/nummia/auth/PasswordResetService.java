package com.devfalco.nummia.auth;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.security.ratelimit.LoginAttemptService;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;

/**
 * Fluxo de "esqueci minha senha": gera um link de uso único, enviado por e-mail, e troca a
 * senha quando o link é usado. As respostas nunca revelam se um e-mail está cadastrado.
 */
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final String INVALID_LINK = "Link de redefinição inválido ou expirado. Solicite um novo.";

    private final UserRepository users;
    private final PasswordResetTokenRepository resetTokens;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final EmailService emailService;
    private final AuditService audit;
    private final NummiaProperties properties;
    private final LoginAttemptService loginAttempts;

    @Transactional
    public void requestReset(String email) {
        User user = users.findByEmailIgnoreCase(email.trim().toLowerCase(Locale.ROOT)).orElse(null);
        if (user == null) {
            return;
        }
        Instant now = Instant.now();
        var config = properties.passwordReset();
        // Evita disparar vários e-mails seguidos para o mesmo usuário.
        if (resetTokens.existsByUserIdAndCreatedAtAfter(user.getId(), now.minus(config.resendInterval()))) {
            return;
        }
        resetTokens.invalidateAllByUserId(user.getId(), now);

        String raw = TokenHasher.newToken();
        PasswordResetToken token = new PasswordResetToken();
        token.setUserId(user.getId());
        token.setTokenHash(TokenHasher.sha256(raw));
        token.setCreatedAt(now);
        token.setExpiresAt(now.plus(config.tokenTtl()));
        resetTokens.save(token);
        audit.log(user.getId(), "PASSWORD_RESET_REQUESTED");

        String link = properties.frontendUrl() + "/redefinir-senha?token="
                + URLEncoder.encode(raw, StandardCharsets.UTF_8);
        emailService.sendPasswordReset(user.getEmail(), user.getName(), link, config.tokenTtl());
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordResetToken token = resetTokens.findByTokenHash(TokenHasher.sha256(rawToken))
                .filter(PasswordResetToken::isUsable)
                .orElseThrow(() -> new BusinessException(INVALID_LINK));
        User user = users.findById(token.getUserId())
                .orElseThrow(() -> new BusinessException(INVALID_LINK));

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        token.setUsedAt(Instant.now());
        resetTokens.invalidateAllByUserId(user.getId(), Instant.now());
        // Encerra as sessões abertas: quem pediu a troca pode estar recuperando uma conta invadida.
        refreshTokens.revokeAllByUserId(user.getId());
        // Quem provou ser dono do e-mail não deve continuar bloqueado por tentativas antigas.
        loginAttempts.reset(user.getEmail());
        audit.log(user.getId(), "PASSWORD_RESET");
    }

    @Scheduled(cron = "0 15 3 * * *")
    @Transactional
    public void purgeExpiredTokens() {
        resetTokens.deleteExpiredOrUsed(Instant.now());
    }
}
