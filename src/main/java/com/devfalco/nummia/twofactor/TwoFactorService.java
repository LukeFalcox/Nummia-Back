package com.devfalco.nummia.twofactor;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.twofactor.dto.RecoveryCodesResponse;
import com.devfalco.nummia.twofactor.dto.TwoFactorSetupResponse;
import com.devfalco.nummia.twofactor.dto.TwoFactorStatusResponse;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.OptionalLong;
import java.util.UUID;

/** Ativação, desativação e conferência da verificação em duas etapas (TOTP). */
@Service
@RequiredArgsConstructor
public class TwoFactorService {

    static final int RECOVERY_CODES = 10;
    static final String INVALID_CODE = "Código inválido. Confira se o horário do celular está correto e tente de novo.";

    /** Sem caracteres confundíveis (0/o, 1/l/i). */
    private static final String RECOVERY_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository users;
    private final RecoveryCodeRepository recoveryCodes;
    private final SecretCipher cipher;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final NummiaProperties properties;

    @Transactional(readOnly = true)
    public TwoFactorStatusResponse status(UUID userId) {
        User user = get(userId);
        long remaining = user.isTwoFactorEnabled() ? recoveryCodes.countByUserIdAndUsedAtIsNull(userId) : 0;
        return new TwoFactorStatusResponse(user.isTwoFactorEnabled(), user.getTwoFactorEnabledAt(), remaining);
    }

    /** Gera um segredo novo (ativação pendente) e os dados do QR code. */
    @Transactional
    public TwoFactorSetupResponse setup(UUID userId) {
        User user = get(userId);
        if (user.isTwoFactorEnabled()) {
            throw new BusinessException("A verificação em duas etapas já está ativada.");
        }
        String secret = Totp.newSecret();
        user.setTwoFactorSecret(cipher.encrypt(secret));
        user.setTwoFactorLastStep(null);
        return new TwoFactorSetupResponse(secret, otpauthUri(user.getEmail(), secret));
    }

    /** Confirma a ativação com o primeiro código do app e devolve os códigos de recuperação. */
    @Transactional
    public RecoveryCodesResponse enable(UUID userId, String code) {
        User user = get(userId);
        if (user.isTwoFactorEnabled()) {
            throw new BusinessException("A verificação em duas etapas já está ativada.");
        }
        if (user.getTwoFactorSecret() == null) {
            throw new BusinessException("Gere o QR code antes de ativar a verificação em duas etapas.");
        }
        if (!verifyTotp(user, code)) {
            throw new BusinessException(INVALID_CODE);
        }
        user.setTwoFactorEnabled(true);
        user.setTwoFactorEnabledAt(Instant.now());
        audit.log(userId, "TWO_FACTOR_ENABLED");
        return new RecoveryCodesResponse(newRecoveryCodes(userId));
    }

    /** Desativa exigindo a senha e um código (do app ou de recuperação). */
    @Transactional
    public void disable(UUID userId, String password, String code) {
        User user = get(userId);
        requireEnabled(user);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new BusinessException("Senha incorreta.");
        }
        if (!verifyCode(user, code)) {
            throw new BusinessException(INVALID_CODE);
        }
        user.setTwoFactorEnabled(false);
        user.setTwoFactorSecret(null);
        user.setTwoFactorEnabledAt(null);
        user.setTwoFactorLastStep(null);
        recoveryCodes.deleteAllByUserId(userId);
        audit.log(userId, "TWO_FACTOR_DISABLED");
    }

    /** Gera novos códigos de recuperação (os antigos deixam de valer). */
    @Transactional
    public RecoveryCodesResponse regenerateRecoveryCodes(UUID userId, String code) {
        User user = get(userId);
        requireEnabled(user);
        if (!verifyTotp(user, code)) {
            throw new BusinessException(INVALID_CODE);
        }
        audit.log(userId, "TWO_FACTOR_RECOVERY_CODES_REGENERATED");
        return new RecoveryCodesResponse(newRecoveryCodes(userId));
    }

    /**
     * Confere o código da segunda etapa do login: 6 dígitos do app ou um código de recuperação
     * (que é consumido). Deve ser chamado dentro de uma transação.
     */
    public boolean verifyCode(User user, String code) {
        String clean = code == null ? "" : code.replaceAll("\\s", "");
        if (clean.matches("\\d{6}")) {
            return verifyTotp(user, clean);
        }
        String normalized = clean.replace("-", "").toLowerCase(Locale.ROOT);
        return recoveryCodes.findFirstByUserIdAndCodeHashAndUsedAtIsNull(user.getId(), TokenHasher.sha256(normalized))
                .map(rc -> {
                    rc.setUsedAt(Instant.now());
                    audit.log(user.getId(), "TWO_FACTOR_RECOVERY_CODE_USED");
                    return true;
                })
                .orElse(false);
    }

    private boolean verifyTotp(User user, String code) {
        if (user.getTwoFactorSecret() == null) {
            return false;
        }
        String secret = cipher.decrypt(user.getTwoFactorSecret());
        OptionalLong step = Totp.verify(secret, code == null ? null : code.replaceAll("\\s", ""),
                user.getTwoFactorLastStep(), Instant.now());
        step.ifPresent(user::setTwoFactorLastStep);
        return step.isPresent();
    }

    private List<String> newRecoveryCodes(UUID userId) {
        recoveryCodes.deleteAllByUserId(userId);
        Instant now = Instant.now();
        List<String> plain = new ArrayList<>(RECOVERY_CODES);
        for (int i = 0; i < RECOVERY_CODES; i++) {
            String code = randomRecoveryCode();
            plain.add(code.substring(0, 5) + "-" + code.substring(5));
            RecoveryCode rc = new RecoveryCode();
            rc.setUserId(userId);
            rc.setCodeHash(TokenHasher.sha256(code));
            rc.setCreatedAt(now);
            recoveryCodes.save(rc);
        }
        return plain;
    }

    private static String randomRecoveryCode() {
        StringBuilder sb = new StringBuilder(10);
        for (int i = 0; i < 10; i++) {
            sb.append(RECOVERY_ALPHABET.charAt(RANDOM.nextInt(RECOVERY_ALPHABET.length())));
        }
        return sb.toString();
    }

    private String otpauthUri(String email, String secret) {
        String issuer = properties.twoFactor().issuer();
        String label = URLEncoder.encode(issuer + ":" + email, StandardCharsets.UTF_8).replace("+", "%20");
        return "otpauth://totp/" + label + "?secret=" + secret
                + "&issuer=" + URLEncoder.encode(issuer, StandardCharsets.UTF_8).replace("+", "%20")
                + "&algorithm=SHA1&digits=6&period=30";
    }

    private static void requireEnabled(User user) {
        if (!user.isTwoFactorEnabled()) {
            throw new BusinessException("A verificação em duas etapas não está ativada.");
        }
    }

    private User get(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("Usuário não encontrado."));
    }
}
