package com.devfalco.nummia.investment;

import com.devfalco.nummia.investment.dto.AssetDetailsResponse;
import com.devfalco.nummia.investment.dto.B3ImportResponse;
import com.devfalco.nummia.investment.dto.InvestmentIncomeResponse;
import com.devfalco.nummia.investment.dto.InvestmentRequest;
import com.devfalco.nummia.investment.dto.InvestmentResponse;
import com.devfalco.nummia.investment.dto.InvestmentSummaryResponse;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.devfalco.nummia.common.exception.BusinessException;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Tag(name = "Investimentos", description = "Carteira de investimentos (manual e Open Finance)")
@RestController
@RequestMapping("/api/investments")
@RequiredArgsConstructor
public class InvestmentController {

    private final InvestmentService service;
    private final InvestmentIncomeService income;
    private final AssetDetailsService details;
    private final CurrentUser currentUser;

    @GetMapping
    public List<InvestmentResponse> list() {
        return service.list(currentUser.dataOwnerId());
    }

    @Operation(summary = "Totais da carteira e divisão por classe")
    @GetMapping("/summary")
    public InvestmentSummaryResponse summary() {
        return service.summary(currentUser.dataOwnerId());
    }

    @Operation(summary = "Proventos por mês e por ativo, com o preço médio (planilha de Movimentação da B3)")
    @GetMapping("/income")
    public InvestmentIncomeResponse income() {
        return income.income(currentUser.dataOwnerId());
    }

    @Operation(summary = "Um investimento com P/VP, P/L, rendimento e os dados do fundo ou da empresa (CVM)")
    @GetMapping("/{id}/details")
    public AssetDetailsResponse details(@PathVariable UUID id) {
        return details.details(currentUser.dataOwnerId(), id);
    }

    @Operation(summary = "Lança um investimento à mão")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public InvestmentResponse create(@Valid @RequestBody InvestmentRequest request) {
        return service.create(currentUser.dataOwnerId(), request);
    }

    @Operation(summary = "Importa a planilha de Posição (substitui a anterior) ou de Movimentação (proventos e preço médio) da B3")
    @PostMapping(path = "/import/b3", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public B3ImportResponse importB3(@RequestPart("file") MultipartFile file) {
        try {
            return service.importB3(currentUser.dataOwnerId(), file.getBytes());
        } catch (IOException e) {
            throw new BusinessException("Não foi possível ler o arquivo enviado.");
        }
    }

    @Operation(summary = "Remove todos os investimentos importados da planilha da B3")
    @DeleteMapping("/import/b3")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearB3() {
        service.clearB3(currentUser.dataOwnerId());
    }

    @Operation(summary = "Remove só a Posição da B3 (proventos e preço médio ficam)")
    @DeleteMapping("/import/b3/positions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clearB3Positions() {
        service.clearB3Positions(currentUser.dataOwnerId());
    }

    @PutMapping("/{id}")
    public InvestmentResponse update(@PathVariable UUID id, @Valid @RequestBody InvestmentRequest request) {
        return service.update(currentUser.dataOwnerId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        service.delete(currentUser.dataOwnerId(), id);
    }
}
