package com.devfalco.nummia.user;

import com.devfalco.nummia.common.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User extends BaseEntity {

    @Column(nullable = false, length = 120)
    private String name;

    @Column(nullable = false, unique = true, length = 160)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role = Role.USER;

    @Column(nullable = false, length = 3)
    private String currency = "BRL";

    @Column(name = "monthly_income", precision = 15, scale = 2)
    private java.math.BigDecimal monthlyIncome;

    @Column(name = "ai_assistant_enabled", nullable = false)
    private boolean aiAssistantEnabled = true;

    @Column(name = "notifications_enabled", nullable = false)
    private boolean notificationsEnabled = true;

    /** Aviso diário com as notícias de investimentos. Só quem ativa recebe. */
    @Column(name = "news_alerts_enabled", nullable = false)
    private boolean newsAlertsEnabled;

    /** Canais do YouTube que a pessoa não quer ver nas notícias, separados por vírgula. */
    @Column(name = "hidden_video_channels", nullable = false, length = 500)
    private String hiddenVideoChannels = "";

    @Column(name = "two_factor_enabled", nullable = false)
    private boolean twoFactorEnabled;

    /** Segredo TOTP criptografado (AES-GCM). Com 2FA desativada e segredo presente = ativação pendente. */
    @Column(name = "two_factor_secret")
    private String twoFactorSecret;

    @Column(name = "two_factor_enabled_at")
    private java.time.Instant twoFactorEnabledAt;

    /** Último intervalo TOTP aceito, para impedir a reutilização de um código. */
    @Column(name = "two_factor_last_step")
    private Long twoFactorLastStep;

    /** Último dia do teste grátis do Premium (null = sem teste). */
    @Column(name = "premium_trial_ends_on")
    private java.time.LocalDate premiumTrialEndsOn;

    /** Origem do cadastro (UTM do primeiro acesso e domínio de referência). */
    @Column(name = "signup_source", length = 100)
    private String signupSource;

    @Column(name = "signup_medium", length = 100)
    private String signupMedium;

    @Column(name = "signup_campaign", length = 100)
    private String signupCampaign;

    @Column(name = "signup_content", length = 100)
    private String signupContent;

    @Column(name = "signup_referrer", length = 100)
    private String signupReferrer;
}
