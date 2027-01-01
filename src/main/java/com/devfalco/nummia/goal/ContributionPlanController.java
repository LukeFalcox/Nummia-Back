package com.devfalco.nummia.goal;

import com.devfalco.nummia.goal.dto.ContributionPlanRequest;
import com.devfalco.nummia.goal.dto.ContributionPlanResponse;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.YearMonth;
import java.util.List;

@Tag(name = "Diário de aportes", description = "Plano de investimento de cada mês")
@RestController
@RequestMapping("/api/contribution-plans")
@RequiredArgsConstructor
public class ContributionPlanController {

    private final ContributionPlanService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Lista os meses planejados, do mais antigo ao mais novo")
    @GetMapping
    public List<ContributionPlanResponse> list() {
        return service.list(currentUser.dataOwnerId());
    }

    @Operation(summary = "Grava o plano do mês inteiro (yyyy-MM), substituindo o anterior")
    @PutMapping("/{month}")
    public ContributionPlanResponse save(@PathVariable @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
                                         @Valid @RequestBody ContributionPlanRequest request) {
        return service.save(currentUser.dataOwnerId(), month, request);
    }
}
