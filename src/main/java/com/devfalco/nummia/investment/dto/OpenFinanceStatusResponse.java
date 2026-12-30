package com.devfalco.nummia.investment.dto;

/**
 * @param enabled        este usuário pode conectar (sem isso, só planilha da B3 e lançamento manual)
 * @param includeSandbox o widget deve mostrar as instituições de teste
 * @param canConnect     o plano do usuário permite mais uma conexão
 * @param maxConnections limite de conexões do plano (null = ilimitado)
 * @param personal       conecta colando o código do MeuPluggy, sem o widget
 */
public record OpenFinanceStatusResponse(boolean enabled, boolean includeSandbox, boolean canConnect,
                                        Integer maxConnections, boolean personal) {
}
