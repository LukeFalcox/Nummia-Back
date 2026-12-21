package com.devfalco.nummia.investment.dto;

/**
 * @param enabled        o servidor tem credenciais da Pluggy (sem elas, só lançamento manual)
 * @param includeSandbox o widget deve mostrar as instituições de teste
 * @param canConnect     o plano do usuário permite mais uma conexão
 * @param maxConnections limite de conexões do plano (null = ilimitado)
 */
public record OpenFinanceStatusResponse(boolean enabled, boolean includeSandbox, boolean canConnect,
                                        Integer maxConnections) {
}
