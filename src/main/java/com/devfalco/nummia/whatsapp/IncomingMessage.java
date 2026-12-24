package com.devfalco.nummia.whatsapp;

import java.time.Instant;

/**
 * Mensagem recebida, já fora do formato da Meta.
 *
 * @param phone      telefone com DDI (null se a Meta omitir)
 * @param metaUserId id da pessoa para o nosso número (null em payloads antigos)
 * @param text       texto, ou null se não for mensagem de texto (áudio, foto...)
 */
record IncomingMessage(String id, String phone, String metaUserId, String text, Instant sentAt) {
}
