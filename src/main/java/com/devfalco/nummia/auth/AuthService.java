package com.devfalco.nummia.auth;

import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.auth.dto.AuthResponse;
import com.devfalco.nummia.auth.dto.LoginRequest;
import com.devfalco.nummia.auth.dto.LoginResponse;
import com.devfalco.nummia.auth.dto.TwoFactorChallengeResponse;
import com.devfalco.nummia.twofactor.TwoFactorChallengeStore;
import com.devfalco.nummia.twofactor.TwoFactorService;
import com.devfalco.nummia.auth.dto.RegisterRequest;
import com.devfalco.nummia.auth.dto.SignupSource;
import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.category.CategoryService;
import com.devfalco.nummia.common.exception.ConflictException;
import com.devfalco.nummia.common.exception.UnauthorizedException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.security.JwtService;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.security.ratelimit.LoginAttemptService;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import com.devfalco.nummia.user.dto.UserResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

@Service
@RequiredArgsConstructor
public class AuthService {

    /** Por quanto tempo um refresh token recém-trocado ainda é aceito (outra aba, resposta perdida). */
    static final Duration ROTATION_GRACE = Duration.ofSeconds(60);

    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CategoryService categoryService;
    private final AuditService audit;
    private final NummiaProperties properties;
    private final LoginAttemptService loginAttempts;
    private final TwoFactorChallengeStore twoFactorChallenges;
    private final TwoFactorService twoFactor;
    private final ApplicationEventPublisher events;
    private final PlanService plans;

    @Transactional
    public AuthResponse register(RegisterRequest req) {
        String email = normalize(req.email());
        if (users.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("Já existe uma conta cadastrada com este e-mail.");
        }
        User user = new User();
        user.setName(req.name().trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        applySource(user, req.source());
        user.setPremiumTrialEndsOn(plans.newTrialEnd());
        users.save(user);
        categoryService.createDefaults(user.getId());
        audit.log(user.getId(), "USER_REGISTERED");
        events.publishEvent(new UserRegisteredEvent(user.getEmail(), user.getName()));
        return issueTokens(user);
    }

    private static void applySource(User user, SignupSource source) {
        if (source == null) {
            return;
        }
        user.setSignupSource(sourceValue(source.source()));
        user.setSignupMedium(sourceValue(source.medium()));
        user.setSignupCampaign(sourceValue(source.campaign()));
        user.setSignupContent(sourceValue(source.content()));
        user.setSignupReferrer(sourceValue(source.referrer()));
    }

    /** Valor de origem limpo: sem espaços nas pontas, vazio vira null, no máximo 100 caracteres. */
    private static String sourceValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String v = value.strip();
        return v.length() > 100 ? v.substring(0, 100) : v;
    }

    /**
     * Primeira etapa do login. Sem 2FA, devolve os tokens; com 2FA, devolve um desafio que deve
     * ser concluído com o código do app em {@link #completeTwoFactorLogin}.
     */
    @Transactional
    public LoginResponse login(LoginRequest req) {
        String email = normalize(req.email());
        loginAttempts.checkNotLocked(email);
        User user = users.findByEmailIgnoreCase(email).orElse(null);
        if (user == null || !passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            loginAttempts.recordFailure(email);
            audit.log(user != null ? user.getId() : null, "LOGIN_FAILED");
            throw new UnauthorizedException("E-mail ou senha inválidos.");
        }
        if (user.isTwoFactorEnabled()) {
            // O contador de falhas só zera quando o código também estiver certo.
            String challenge = twoFactorChallenges.create(user.getId(), email);
            audit.log(user.getId(), "LOGIN_PASSWORD_OK_2FA_PENDING");
            return new TwoFactorChallengeResponse(true, challenge, twoFactorChallenges.ttl().toSeconds());
        }
        loginAttempts.reset(email);
        audit.log(user.getId(), "LOGIN");
        return issueTokens(user);
    }

    /** Segunda etapa do login: código do app autenticador ou código de recuperação. */
    @Transactional
    public AuthResponse completeTwoFactorLogin(String challengeToken, String code) {
        TwoFactorChallengeStore.Challenge challenge = twoFactorChallenges.find(challengeToken)
                .orElseThrow(() -> new UnauthorizedException(
                        "A verificação expirou. Entre com seu e-mail e senha novamente."));
        loginAttempts.checkNotLocked(challenge.email());
        User user = users.findById(challenge.userId())
                .filter(User::isTwoFactorEnabled)
                .orElseThrow(() -> new UnauthorizedException(
                        "A verificação expirou. Entre com seu e-mail e senha novamente."));
        if (!twoFactor.verifyCode(user, code)) {
            twoFactorChallenges.recordFailure(challengeToken);
            loginAttempts.recordFailure(challenge.email());
            audit.log(user.getId(), "LOGIN_2FA_FAILED");
            throw new UnauthorizedException("Código inválido.");
        }
        twoFactorChallenges.remove(challengeToken);
        loginAttempts.reset(challenge.email());
        audit.log(user.getId(), "LOGIN");
        return issueTokens(user);
    }

    /** Troca um refresh token válido por um novo par de tokens (rotação). */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public AuthResponse refresh(String rawToken) {
        RefreshToken token = refreshTokens.findByTokenHash(TokenHasher.sha256(rawToken))
                .orElseThrow(() -> new UnauthorizedException("Refresh token inválido."));
        if (token.isRevoked() && !token.isRecentlyRotated(ROTATION_GRACE)) {
            // Reuso de token revogado: possível vazamento. Revoga todas as sessões do usuário.
            refreshTokens.revokeAllByUserId(token.getUserId());
            audit.log(token.getUserId(), "REFRESH_TOKEN_REUSE");
            throw new UnauthorizedException("Refresh token inválido.");
        }
        if (!token.isRevoked()) {
            if (!token.isActive()) {
                throw new UnauthorizedException("Refresh token expirado.");
            }
            token.setRevoked(true);
            token.setRotatedAt(Instant.now());
        }
        User user = users.findById(token.getUserId())
                .orElseThrow(() -> new UnauthorizedException("Refresh token inválido."));
        return issueTokens(user);
    }

    @Transactional
    public void logout(String rawToken) {
        refreshTokens.findByTokenHash(TokenHasher.sha256(rawToken)).ifPresent(token -> {
            token.setRevoked(true);
            token.setRotatedAt(null);
            audit.log(token.getUserId(), "LOGOUT");
        });
    }

    @Scheduled(cron = "0 0 3 * * *")
    @Transactional
    public void purgeExpiredTokens() {
        refreshTokens.deleteExpiredOrRevoked(Instant.now(), Instant.now().minus(ROTATION_GRACE));
    }

    private AuthResponse issueTokens(User user) {
        String raw = TokenHasher.newToken();
        RefreshToken token = new RefreshToken();
        token.setUserId(user.getId());
        token.setTokenHash(TokenHasher.sha256(raw));
        token.setCreatedAt(Instant.now());
        token.setExpiresAt(Instant.now().plus(properties.jwt().refreshTokenTtl()));
        refreshTokens.save(token);
        return new AuthResponse(jwtService.generateAccessToken(user), raw, "Bearer",
                jwtService.accessTokenTtlSeconds(), UserResponse.from(user));
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
