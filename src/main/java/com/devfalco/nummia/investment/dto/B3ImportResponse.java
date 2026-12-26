package com.devfalco.nummia.investment.dto;

/**
 * @param imported  investimentos trazidos da planilha de Posição
 * @param movements linhas trazidas da planilha de Movimentação (proventos e preço médio)
 */
public record B3ImportResponse(int imported, int movements) {
}
