package com.devfalco.nummia.whatsapp.dto;

import java.util.UUID;

/**
 * @param available        false = recurso desligado no servidor (o front esconde o card)
 * @param phone            telefone conectado, mascarado
 * @param repliesAvailable false = acabaram as confirmações do mês (os gastos continuam entrando)
 */
public record WhatsappStatusResponse(boolean available, boolean connected, String phone, UUID defaultAccountId,
                                     boolean repliesAvailable) {
}
