package com.devfalco.nummia.transaction.importer;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Extrato automático", description = "Lançamentos das contas conectadas pelo MeuPluggy")
@RestController
@RequestMapping("/api/open-finance/feeds")
@RequiredArgsConstructor
public class BankFeedController {

    private final BankFeedService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Contas e cartões das conexões, com a conta do Nummia sugerida para cada um")
    @GetMapping
    public List<BankFeedDtos.FeedResponse> list() {
        return service.list(currentUser.dataOwnerId());
    }

    @Operation(summary = "Liga o extrato automático das contas escolhidas e traz os lançamentos")
    @PostMapping("/activate")
    public BankFeedDtos.SyncResult activate(@Valid @RequestBody BankFeedDtos.ActivateRequest request) {
        return service.activate(currentUser.dataOwnerId(), request);
    }

    @Operation(summary = "Traz agora os lançamentos novos")
    @PostMapping("/sync")
    public BankFeedDtos.SyncResult sync() {
        return service.syncAll(currentUser.dataOwnerId());
    }

    @Operation(summary = "Passa o extrato para a conta que já tinha os mesmos lançamentos e apaga a repetição")
    @PostMapping("/{id}/merge")
    public BankFeedDtos.SyncResult merge(@PathVariable UUID id) {
        return service.merge(currentUser.dataOwnerId(), id);
    }

    @Operation(summary = "Desliga uma conta; removeTransactions apaga também o que veio por ela")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable UUID id, @RequestParam(defaultValue = "false") boolean removeTransactions) {
        service.deactivate(currentUser.dataOwnerId(), id, removeTransactions);
    }
}
