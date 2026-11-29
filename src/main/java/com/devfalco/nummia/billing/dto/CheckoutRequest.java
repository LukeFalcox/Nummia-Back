package com.devfalco.nummia.billing.dto;

import com.devfalco.nummia.billing.BillingCycle;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** O CPF/CNPJ é exigido pelo Asaas para emitir a cobrança; não é guardado pela Nummia. */
public record CheckoutRequest(@NotNull BillingCycle cycle, @NotBlank @Size(max = 20) String cpfCnpj) {
}
