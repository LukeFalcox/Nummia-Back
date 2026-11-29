package com.devfalco.nummia.billing.dto;

/** Página de pagamento do Asaas (Pix, boleto ou cartão). */
public record CheckoutResponse(String invoiceUrl) {
}
