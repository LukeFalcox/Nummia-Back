package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.common.exception.BusinessException;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Tag(name = "Movimentações", description = "Receitas, despesas e transferências")
@RestController
@RequestMapping("/api/transactions/import")
@RequiredArgsConstructor
public class StatementImportController {

    private final StatementImportService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Lê um extrato OFX ou CSV e devolve os lançamentos para revisão (não grava nada)")
    @PostMapping(path = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportPreviewResponse preview(@RequestParam UUID accountId, @RequestPart("file") MultipartFile file) {
        try {
            return service.preview(currentUser.dataOwnerId(), accountId, file.getBytes());
        } catch (IOException e) {
            throw new BusinessException("Não foi possível ler o arquivo enviado.");
        }
    }

    @Operation(summary = "Grava os lançamentos revisados do extrato na conta")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ImportResult importAll(@Valid @RequestBody ImportRequest request) {
        return service.importAll(currentUser.dataOwnerId(), request);
    }
}
