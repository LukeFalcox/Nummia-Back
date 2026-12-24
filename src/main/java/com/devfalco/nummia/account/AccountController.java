package com.devfalco.nummia.account;

import com.devfalco.nummia.account.dto.AccountRequest;
import com.devfalco.nummia.account.dto.AccountResponse;
import com.devfalco.nummia.household.PersonFilter;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Contas", description = "Contas financeiras e cartões")
@RestController
@RequestMapping("/api/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountService service;
    private final CurrentUser currentUser;
    private final com.devfalco.nummia.account.invoice.CardInvoiceService invoices;

    @Operation(summary = "Fatura do cartão no mês do vencimento (yyyy-MM); sem mês, a fatura aberta hoje")
    @GetMapping("/{id}/invoice")
    public com.devfalco.nummia.account.invoice.InvoiceResponse invoice(
            @PathVariable UUID id,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(pattern = "yyyy-MM")
            java.time.YearMonth month) {
        return invoices.invoice(currentUser.dataOwnerId(), id, month);
    }

    @Operation(summary = "Totais da fatura aberta e das próximas (inclui parcelas futuras); past = quantas já fechadas vêm antes")
    @GetMapping("/{id}/invoices")
    public List<com.devfalco.nummia.account.invoice.InvoiceResponse> upcomingInvoices(
            @PathVariable UUID id, @RequestParam(defaultValue = "12") int count,
            @RequestParam(defaultValue = "0") int past) {
        return invoices.upcoming(currentUser.dataOwnerId(), id, count, past);
    }

    @Operation(summary = "Lista contas com saldo atual")
    @GetMapping
    public List<AccountResponse> list(@RequestParam(defaultValue = "false") boolean includeArchived,
                                      @RequestParam(defaultValue = "ALL") PersonFilter person) {
        return service.list(currentUser.dataOwnerId(), includeArchived, person);
    }

    @GetMapping("/{id}")
    public AccountResponse find(@PathVariable UUID id) {
        return service.find(currentUser.dataOwnerId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@Valid @RequestBody AccountRequest request) {
        return service.create(currentUser.dataOwnerId(), request);
    }

    @PutMapping("/{id}")
    public AccountResponse update(@PathVariable UUID id, @Valid @RequestBody AccountRequest request) {
        return service.update(currentUser.dataOwnerId(), id, request);
    }

    @Operation(summary = "Exclui uma conta sem movimentações")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(currentUser.dataOwnerId(), id);
    }
}
