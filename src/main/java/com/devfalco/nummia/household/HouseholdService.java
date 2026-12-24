package com.devfalco.nummia.household;

import com.devfalco.nummia.account.AccountRepository;
import com.devfalco.nummia.audit.AuditLogRepository;
import com.devfalco.nummia.audit.AuditService;
import com.devfalco.nummia.billing.PlanLimitException;
import com.devfalco.nummia.billing.PlanService;
import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.common.exception.ConflictException;
import com.devfalco.nummia.common.exception.NotFoundException;
import com.devfalco.nummia.common.exception.TooManyRequestsException;
import com.devfalco.nummia.config.NummiaProperties;
import com.devfalco.nummia.email.EmailService;
import com.devfalco.nummia.household.dto.HouseholdResponse;
import com.devfalco.nummia.household.dto.InviteCreatedResponse;
import com.devfalco.nummia.household.dto.InvitePreview;
import com.devfalco.nummia.security.TokenHasher;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Conta família/casal (2 pessoas no Grátis, mais no Premium): o dono convida pessoas por e-mail e quem aceita passa a ver e
 * lançar nos dados do dono. Os dados próprios do membro ficam guardados e voltam se ele sair.
 */
@Service
@RequiredArgsConstructor
public class HouseholdService {

    static final Duration INVITE_TTL = Duration.ofDays(7);
    /** Cada convite envia um e-mail: o teto evita usar a conta para mandar spam. */
    static final int MAX_INVITES_PER_DAY = 10;
    private static final String INVITE_SENT = "HOUSEHOLD_INVITE_SENT";

    private final HouseholdMemberRepository members;
    private final HouseholdInviteRepository invites;
    private final UserRepository users;
    private final AccountRepository accounts;
    private final PlanService plans;
    private final EmailService email;
    private final NummiaProperties properties;
    private final AuditService audit;
    private final AuditLogRepository auditLogs;

    /** Pessoas na conta do Premium, incluindo o dono. */
    @Value("${nummia.plans.household-max-members:4}")
    private int maxMembers;

    @Transactional(readOnly = true)
    public HouseholdResponse overview(UUID userId) {
        var membership = members.findByMemberId(userId);
        UUID ownerId = membership.map(HouseholdMember::getOwnerId).orElse(userId);
        List<HouseholdMember> list = members.findByOwnerIdOrderByCreatedAt(ownerId);
        String role = membership.isPresent() ? "MEMBER" : list.isEmpty() ? "NONE" : "OWNER";
        User owner = users.findById(ownerId).orElseThrow(() -> NotFoundException.of("Usuário"));
        List<HouseholdResponse.Person> people = new ArrayList<>();
        people.add(person(owner, true, null));
        for (HouseholdMember m : list) {
            users.findById(m.getMemberId()).ifPresent(u -> people.add(person(u, false, m.getCreatedAt())));
        }
        List<HouseholdResponse.Invite> pending = membership.isPresent() ? List.of()
                : invites.findByOwnerIdAndAcceptedAtIsNullAndExpiresAtAfterOrderByCreatedAt(ownerId, Instant.now())
                .stream().map(i -> new HouseholdResponse.Invite(i.getId(), i.getEmail(), i.getExpiresAt())).toList();
        if ("NONE".equals(role) && !pending.isEmpty()) role = "OWNER";
        boolean premium = plans.isPremium(ownerId);
        return new HouseholdResponse(role, person(owner, true, null), people, pending, maxPeople(premium),
                premium);
    }

    private int maxPeople(boolean premium) {
        return premium ? maxMembers : Math.min(maxMembers, properties.billing().freeMaxHouseholdPeople());
    }

    @Transactional
    public InviteCreatedResponse invite(UUID userId, String rawEmail) {
        if (members.findByMemberId(userId).isPresent()) {
            throw new BusinessException("Só quem criou a conta família pode convidar pessoas.");
        }
        boolean premium = plans.isPremium(userId);
        int limit = maxPeople(premium);
        if (limit < 2) {
            throw new PlanLimitException("HOUSEHOLD", "A conta família faz parte do Premium.");
        }
        User owner = users.findById(userId).orElseThrow(() -> NotFoundException.of("Usuário"));
        String address = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (address.equalsIgnoreCase(owner.getEmail())) {
            throw new BusinessException("Convide outra pessoa: este é o seu e-mail.");
        }
        Instant now = Instant.now();
        var pending = invites.findByOwnerIdAndAcceptedAtIsNullAndExpiresAtAfterOrderByCreatedAt(userId, now);
        boolean alreadyMember = members.findByOwnerIdOrderByCreatedAt(userId).stream()
                .map(m -> users.findById(m.getMemberId()).map(User::getEmail).orElse(""))
                .anyMatch(address::equalsIgnoreCase);
        if (alreadyMember) {
            throw new ConflictException("Esta pessoa já participa da sua conta família.");
        }
        // um convite novo para o mesmo e-mail substitui o anterior
        pending.stream().filter(i -> i.getEmail().equalsIgnoreCase(address)).forEach(invites::delete);
        long taken = 1 + members.countByOwnerId(userId)
                + pending.stream().filter(i -> !i.getEmail().equalsIgnoreCase(address)).count();
        if (taken >= limit) {
            if (!premium && limit < maxMembers) {
                throw new PlanLimitException("HOUSEHOLD",
                        "O plano Grátis permite até %d pessoas na conta família, contando você e os convites pendentes. Assine o Premium para ter até %d."
                                .formatted(limit, maxMembers));
            }
            throw new BusinessException("A conta família aceita até %d pessoas, contando você e os convites pendentes."
                    .formatted(limit));
        }
        if (auditLogs.countByUserIdAndActionAndCreatedAtAfter(userId, INVITE_SENT, now.minus(Duration.ofDays(1)))
                >= MAX_INVITES_PER_DAY) {
            throw new TooManyRequestsException("Você já enviou muitos convites hoje. Tente de novo amanhã.",
                    Duration.ofDays(1));
        }
        String raw = TokenHasher.newToken();
        HouseholdInvite invite = new HouseholdInvite();
        invite.setOwnerId(userId);
        invite.setEmail(address);
        invite.setTokenHash(TokenHasher.sha256(raw));
        invite.setCreatedAt(now);
        invite.setExpiresAt(now.plus(INVITE_TTL));
        invites.save(invite);
        String link = properties.frontendUrl() + "/convite/" + URLEncoder.encode(raw, StandardCharsets.UTF_8);
        email.sendHouseholdInvite(address, owner.getName(), link, INVITE_TTL);
        audit.log(userId, INVITE_SENT, "HouseholdInvite", invite.getId(), address);
        return new InviteCreatedResponse(invite.getId(), address, invite.getExpiresAt(), link);
    }

    @Transactional
    public void cancelInvite(UUID userId, UUID inviteId) {
        invites.delete(invites.findByIdAndOwnerId(inviteId, userId).orElseThrow(() -> NotFoundException.of("Convite")));
    }

    @Transactional(readOnly = true)
    public InvitePreview preview(UUID userId, String token) {
        HouseholdInvite invite = validInvite(token);
        User owner = users.findById(invite.getOwnerId()).orElseThrow(() -> NotFoundException.of("Convite"));
        User me = users.findById(userId).orElseThrow(() -> NotFoundException.of("Usuário"));
        return new InvitePreview(owner.getName(), invite.getEmail(), invite.getExpiresAt(),
                invite.getEmail().equalsIgnoreCase(me.getEmail()), accounts.countByUserIdAndArchivedFalse(userId) > 0);
    }

    @Transactional
    public HouseholdResponse accept(UUID userId, String token) {
        HouseholdInvite invite = validInvite(token);
        User me = users.findById(userId).orElseThrow(() -> NotFoundException.of("Usuário"));
        if (!invite.getEmail().equalsIgnoreCase(me.getEmail())) {
            throw new BusinessException("Este convite foi enviado para outro e-mail. Entre com a conta de "
                    + invite.getEmail() + ".");
        }
        if (invite.getOwnerId().equals(userId)) {
            throw new BusinessException("Você não pode aceitar o seu próprio convite.");
        }
        if (members.findByMemberId(userId).isPresent()) {
            throw new ConflictException("Você já participa de uma conta família. Saia dela antes de aceitar outra.");
        }
        if (members.existsByOwnerId(userId)) {
            throw new ConflictException("Você já tem uma conta família com outras pessoas. Remova-as antes de entrar em outra.");
        }
        if (members.findByMemberId(invite.getOwnerId()).isPresent()) {
            throw new BusinessException("Quem convidou agora participa de outra conta família. Peça um convite novo.");
        }
        HouseholdMember m = new HouseholdMember();
        m.setOwnerId(invite.getOwnerId());
        m.setMemberId(userId);
        m.setCreatedAt(Instant.now());
        members.save(m);
        invite.setAcceptedAt(Instant.now());
        audit.log(invite.getOwnerId(), "HOUSEHOLD_MEMBER_JOINED", "User", userId, me.getEmail());
        return overview(userId);
    }

    @Transactional
    public void removeMember(UUID ownerId, UUID memberId) {
        HouseholdMember m = members.findByMemberId(memberId)
                .filter(x -> x.getOwnerId().equals(ownerId))
                .orElseThrow(() -> NotFoundException.of("Membro"));
        members.delete(m);
        audit.log(ownerId, "HOUSEHOLD_MEMBER_REMOVED", "User", memberId, null);
    }

    @Transactional
    public void leave(UUID memberId) {
        HouseholdMember m = members.findByMemberId(memberId)
                .orElseThrow(() -> new BusinessException("Você não participa de uma conta família."));
        members.delete(m);
        audit.log(m.getOwnerId(), "HOUSEHOLD_MEMBER_LEFT", "User", memberId, null);
    }

    private HouseholdInvite validInvite(String token) {
        HouseholdInvite invite = invites.findByTokenHash(TokenHasher.sha256(token))
                .orElseThrow(() -> NotFoundException.of("Convite"));
        if (invite.getAcceptedAt() != null) {
            throw new BusinessException("Este convite já foi usado.");
        }
        if (invite.getExpiresAt().isBefore(Instant.now())) {
            throw new BusinessException("Este convite expirou. Peça um novo.");
        }
        return invite;
    }

    private static HouseholdResponse.Person person(User u, boolean owner, Instant since) {
        return new HouseholdResponse.Person(u.getId(), u.getName(), u.getEmail(), owner, since);
    }
}
