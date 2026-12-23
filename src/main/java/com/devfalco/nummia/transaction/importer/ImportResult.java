package com.devfalco.nummia.transaction.importer;

/**
 * @param imported           lançamentos criados na conta
 * @param investmentsUpdated aplicações/resgates que só atualizaram a aba Investimentos
 */
public record ImportResult(int imported, int investmentsUpdated) {
}
