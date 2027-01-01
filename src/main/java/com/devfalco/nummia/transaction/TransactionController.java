package com.devfalco.nummia.transaction;

import com.devfalco.nummia.common.web.PageResponse;
import com.devfalco.nummia.household.PersonFilter;
import com.devfalco.nummia.security.CurrentUser;
import com.devfalco.nummia.transaction.dto.OwnMoneyRequest;
import com.devfalco.nummia.transaction.dto.OwnMoneySuggestion;
import com.devfalco.nummia.transaction.dto.TransactionFilter;
import com.devfalco.nummia.transaction.dto.TransactionRequest;
import com.devfalco.nummia.transaction.dto.TransactionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Tag(name = "Movimentações", description = "Receitas, despesas e transferências")
@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService service;
    private final OwnMoneyService ownMoney;
    private final CurrentUser currentUser;

    @Operation(summary = "Lista movimentações com filtros e paginação (ordenadas por data desc)")
    @GetMapping
    public PageResponse<TransactionResponse> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) BigDecimal minAmount,
            @RequestParam(required = false) BigDecimal maxAmount,
            @RequestParam(required = false) Boolean recurring,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "ALL") PersonFilter person,
            @RequestParam(defaultValue = "false") boolean daily,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var filter = new TransactionFilter(from, to, type, accountId, categoryId, minAmount, maxAmount, recurring,
                search, person, daily);
        var pageable = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by(Sort.Order.desc("date"), Sort.Order.desc("createdAt")));
        return service.search(currentUser.dataOwnerId(), filter, pageable);
    }

    @Operation(summary = "Exporta as movimentações (com os mesmos filtros da listagem) em CSV")
    @GetMapping(value = "/export", produces = "text/csv")
    public org.springframework.http.ResponseEntity<byte[]> export(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "ALL") PersonFilter person,
            @RequestParam(defaultValue = "false") boolean daily) {
        var filter = new TransactionFilter(from, to, type, accountId, categoryId, null, null, null, search, person, daily);
        return download(service.exportCsv(currentUser.dataOwnerId(), filter), "csv",
                new org.springframework.http.MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8));
    }

    @Operation(summary = "Exporta as movimentações (com os mesmos filtros da listagem) em planilha .xlsx formatada")
    @GetMapping(value = "/export/xlsx", produces = XLSX)
    public org.springframework.http.ResponseEntity<byte[]> exportXlsx(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "ALL") PersonFilter person,
            @RequestParam(defaultValue = "false") boolean daily) {
        var filter = new TransactionFilter(from, to, type, accountId, categoryId, null, null, null, search, person, daily);
        return download(service.exportXlsx(currentUser.dataOwnerId(), filter), "xlsx",
                org.springframework.http.MediaType.parseMediaType(XLSX));
    }

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private static org.springframework.http.ResponseEntity<byte[]> download(
            byte[] file, String extension, org.springframework.http.MediaType type) {
        String name = "nummia-movimentacoes-" + LocalDate.now() + "." + extension;
        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        org.springframework.http.ContentDisposition.attachment().filename(name).build().toString())
                .contentType(type)
                .body(file);
    }

    @Operation(summary = "Receitas e despesas que parecem dinheiro da própria pessoa (aplicação, resgate, transferência para si)")
    @GetMapping("/own-money/suggestions")
    public java.util.List<OwnMoneySuggestion> ownMoneySuggestions() {
        return ownMoney.suggestions(currentUser.dataOwnerId());
    }

    @Operation(summary = "Diz se os lançamentos são dinheiro próprio (fora das receitas e despesas) ou não")
    @PostMapping("/own-money")
    public java.util.Map<String, Integer> markOwnMoney(@Valid @RequestBody OwnMoneyRequest request) {
        return java.util.Map.of("updated", ownMoney.mark(currentUser.dataOwnerId(), request));
    }

    @GetMapping("/{id}")
    public TransactionResponse find(@PathVariable UUID id) {
        return service.find(currentUser.dataOwnerId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse create(@Valid @RequestBody TransactionRequest request) {
        return service.create(currentUser.dataOwnerId(), request);
    }

    @PutMapping("/{id}")
    public TransactionResponse update(@PathVariable UUID id, @Valid @RequestBody TransactionRequest request) {
        return service.update(currentUser.dataOwnerId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id,
                       @RequestParam(defaultValue = "THIS") TransactionService.DeleteScope scope) {
        service.delete(currentUser.dataOwnerId(), id, scope);
    }
}
