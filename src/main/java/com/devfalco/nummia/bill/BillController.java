package com.devfalco.nummia.bill;

import com.devfalco.nummia.bill.dto.BillListResponse;
import com.devfalco.nummia.bill.dto.BillMatchResponse;
import com.devfalco.nummia.bill.dto.BillRequest;
import com.devfalco.nummia.bill.dto.BillResponse;
import com.devfalco.nummia.bill.dto.PayBillRequest;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Tag(name = "Contas a pagar e receber", description = "Vencimentos, pagamentos e recebimentos")
@RestController
@RequestMapping("/api/bills")
@RequiredArgsConstructor
public class BillController {

    private final BillService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Contas do mês (yyyy-MM; padrão: mês atual) e as pendentes vencidas antes dele")
    @GetMapping
    public BillListResponse list(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "true") boolean includeOverdue,
            @RequestParam(defaultValue = "ALL") PersonFilter person) {
        YearMonth m = month != null ? month : YearMonth.now();
        return service.list(currentUser.dataOwnerId(), from != null ? from : m.atDay(1), to != null ? to : m.atEndOfMonth(),
                includeOverdue, person);
    }

    @GetMapping("/{id}")
    public BillResponse find(@PathVariable UUID id) {
        return service.find(currentUser.dataOwnerId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BillResponse create(@Valid @RequestBody BillRequest request) {
        return service.create(currentUser.dataOwnerId(), request);
    }

    @PutMapping("/{id}")
    public BillResponse update(@PathVariable UUID id, @Valid @RequestBody BillRequest request) {
        return service.update(currentUser.dataOwnerId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(currentUser.dataOwnerId(), id);
    }

    @Operation(summary = "Movimentações que já existem e podem ser o pagamento desta conta")
    @GetMapping("/{id}/matches")
    public List<BillMatchResponse> matches(@PathVariable UUID id) {
        return service.matches(currentUser.dataOwnerId(), id);
    }

    @Operation(summary = "Paga (ou recebe): cria a movimentação na conta escolhida ou usa uma que já existe")
    @PostMapping("/{id}/pay")
    public BillResponse pay(@PathVariable UUID id, @Valid @RequestBody PayBillRequest request) {
        return service.pay(currentUser.dataOwnerId(), id, request);
    }

    @Operation(summary = "Desfaz o pagamento e exclui a movimentação que ele criou")
    @PostMapping("/{id}/unpay")
    public BillResponse unpay(@PathVariable UUID id) {
        return service.unpay(currentUser.dataOwnerId(), id);
    }
}
