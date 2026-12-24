package com.devfalco.nummia.household;

import com.devfalco.nummia.household.dto.HouseholdResponse;
import com.devfalco.nummia.household.dto.InviteCreatedResponse;
import com.devfalco.nummia.household.dto.InvitePreview;
import com.devfalco.nummia.household.dto.InviteRequest;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@Tag(name = "Conta família", description = "Duas ou mais pessoas no mesmo orçamento (2 no Grátis, mais no Premium)")
@RestController
@RequestMapping("/api/household")
@RequiredArgsConstructor
public class HouseholdController {

    private final HouseholdService service;
    private final CurrentUser currentUser;

    @GetMapping
    public HouseholdResponse overview() {
        return service.overview(currentUser.id());
    }

    @Operation(summary = "Convida uma pessoa por e-mail, até o limite do plano; devolve o link do convite")
    @PostMapping("/invites")
    @ResponseStatus(HttpStatus.CREATED)
    public InviteCreatedResponse invite(@Valid @RequestBody InviteRequest request) {
        return service.invite(currentUser.id(), request.email());
    }

    @DeleteMapping("/invites/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelInvite(@PathVariable UUID id) {
        service.cancelInvite(currentUser.id(), id);
    }

    @Operation(summary = "Mostra quem convidou, antes de aceitar")
    @GetMapping("/invites/token/{token}")
    public InvitePreview preview(@PathVariable String token) {
        return service.preview(currentUser.id(), token);
    }

    @PostMapping("/invites/token/{token}/accept")
    public HouseholdResponse accept(@PathVariable String token) {
        return service.accept(currentUser.id(), token);
    }

    @DeleteMapping("/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(@PathVariable UUID memberId) {
        service.removeMember(currentUser.id(), memberId);
    }

    @PostMapping("/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave() {
        service.leave(currentUser.id());
    }
}
