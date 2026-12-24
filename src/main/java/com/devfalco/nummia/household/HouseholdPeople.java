package com.devfalco.nummia.household;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.user.User;
import com.devfalco.nummia.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Decide de quem é um lançamento, uma conta ou uma conta a pagar na conta família. */
@Component
@RequiredArgsConstructor
public class HouseholdPeople {

    private final HouseholdMemberRepository members;
    private final UserRepository users;

    public boolean contains(UUID ownerId, UUID personId) {
        return ownerId.equals(personId)
                || (personId != null && members.findOwnerIdByMemberId(personId).filter(ownerId::equals).isPresent());
    }

    /**
     * Pessoa pedida na requisição: {@code SHARED} = da casa (null), um id = aquela pessoa, ausente =
     * {@code fallback}. Quem já saiu da família só é aceito se o item já era dela ({@code current}).
     */
    public UUID resolve(UUID ownerId, String requested, UUID current, UUID fallback) {
        if (requested == null || requested.isBlank()) return fallback;
        if (PersonFilter.SHARED_VALUE.equalsIgnoreCase(requested.trim())) return null;
        UUID person;
        try {
            person = UUID.fromString(requested.trim());
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Pessoa inválida.");
        }
        if (!person.equals(current) && !contains(ownerId, person)) {
            throw new BusinessException("Esta pessoa não participa da sua conta família.");
        }
        return person;
    }

    /** Valor para repassar a pessoa de um item a outro; null (usa o padrão) se ela já saiu da família. */
    public String asRequest(UUID ownerId, UUID personId) {
        if (personId == null) return PersonFilter.SHARED_VALUE;
        return contains(ownerId, personId) ? personId.toString() : null;
    }

    /** Nomes de quem participa; vazio se a pessoa usa a conta sozinha. */
    public Map<UUID, String> names(UUID ownerId) {
        var list = members.findByOwnerIdOrderByCreatedAt(ownerId);
        Map<UUID, String> names = new LinkedHashMap<>();
        if (list.isEmpty()) return names;
        users.findById(ownerId).map(User::getName).ifPresent(n -> names.put(ownerId, n));
        list.forEach(m -> users.findById(m.getMemberId()).map(User::getName).ifPresent(n -> names.put(m.getMemberId(), n)));
        return names;
    }
}
