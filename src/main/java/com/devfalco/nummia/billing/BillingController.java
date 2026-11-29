package com.devfalco.nummia.billing;

import com.devfalco.nummia.billing.dto.CheckoutRequest;
import com.devfalco.nummia.billing.dto.CheckoutResponse;
import com.devfalco.nummia.billing.dto.PlanOverviewResponse;
import com.devfalco.nummia.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Planos e assinatura", description = "Plano Grátis/Premium e cobrança pelo Asaas")
@RestController
@RequestMapping("/api/billing")
@RequiredArgsConstructor
public class BillingController {

    private final BillingService service;
    private final CurrentUser currentUser;

    @Operation(summary = "Plano atual, assinatura, uso dos limites e preços")
    @GetMapping("/plan")
    public PlanOverviewResponse plan() {
        return service.overview(currentUser.id());
    }

    @Operation(summary = "Assina o Premium e devolve a fatura do Asaas (Pix, boleto ou cartão)")
    @PostMapping("/checkout")
    public CheckoutResponse checkout(@Valid @RequestBody CheckoutRequest request) {
        return service.checkout(currentUser.id(), request.cycle(), request.cpfCnpj());
    }

    @Operation(summary = "Cancela a renovação (o Premium vale até o fim do período pago)")
    @PostMapping("/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel() {
        service.cancel(currentUser.id());
    }
}
