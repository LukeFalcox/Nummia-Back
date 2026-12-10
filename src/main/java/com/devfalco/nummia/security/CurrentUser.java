package com.devfalco.nummia.security;

import com.devfalco.nummia.common.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Acesso ao usuário autenticado na requisição atual (claim {@code sub} do JWT). */
@Component
public class CurrentUser {

    private final org.springframework.beans.factory.ObjectProvider<com.devfalco.nummia.household.HouseholdMemberRepository> members;

    public CurrentUser(
            org.springframework.beans.factory.ObjectProvider<com.devfalco.nummia.household.HouseholdMemberRepository> members) {
        this.members = members;
    }

    /**
     * Dono dos dados financeiros que a requisição usa: o próprio usuário ou, se ele participa de
     * uma conta família, quem a criou. Perfil, senha, 2FA e assinatura continuam com {@link #id()}.
     */
    public UUID dataOwnerId() {
        UUID id = id();
        var repo = members.getIfAvailable();
        return repo == null ? id : repo.findOwnerIdByMemberId(id).orElse(id);
    }

    /** Usuário autenticado, ou null fora de uma requisição (rotinas agendadas). */
    public UUID idOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Jwt jwt ? UUID.fromString(jwt.getSubject()) : null;
    }

    public UUID id() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof Jwt jwt) {
            return UUID.fromString(jwt.getSubject());
        }
        throw new UnauthorizedException("Usuário não autenticado.");
    }
}
