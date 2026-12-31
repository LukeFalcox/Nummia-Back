package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.account.AccountType;
import com.devfalco.nummia.account.FinancialAccount;
import com.devfalco.nummia.transaction.Transaction;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Reconhece o pagamento da fatura do cartão no extrato. Ele aparece nos dois lados (saída na conta
 * do banco, entrada no cartão) e precisa virar uma transferência: as compras do cartão já são as
 * despesas, e contar o pagamento também dobraria os gastos.
 */
final class CardPaymentDetector {

    private static final String PAY = "\\b(pagamento|pagto|pgto|pgt|pag|deb(ito)? aut\\w*)\\b";
    private static final Pattern PAYMENT = Pattern.compile(PAY);
    private static final Pattern INVOICE = Pattern.compile(
            "\\b(fatura|cartao (de )?credito|cart(ao)? cred\\w*|cartao)\\b");
    /** "Pagamento com cartão" é compra; faturas destas empresas são contas de consumo. */
    private static final Pattern NOT_CARD = Pattern.compile(
            "\\b(com (o )?cartao|cartao (de )?debito|estorno|vivo|claro|tim|oi|telefonica|internet|energia|enel|cemig"
                    + "|copel|cpfl|light|neoenergia|equatorial|sabesp|agua|luz|gas|comgas)\\b");

    private final FinancialAccount account;
    private final List<FinancialAccount> candidates;
    private final List<Transaction> pastTransfers;

    /**
     * @param account       conta do extrato
     * @param accounts      contas ativas do usuário
     * @param pastTransfers transferências anteriores da conta, da mais recente para a mais antiga
     */
    CardPaymentDetector(FinancialAccount account, List<FinancialAccount> accounts, List<Transaction> pastTransfers) {
        this.account = account;
        boolean card = isCard(account);
        this.candidates = accounts.stream()
                .filter(a -> !a.getId().equals(account.getId()) && isCard(a) != card).toList();
        this.pastTransfers = pastTransfers;
    }

    boolean isPayment(StatementParser.Row row) {
        String text = StatementParser.normalize(row.description());
        if (NOT_CARD.matcher(text).find() || !PAYMENT.matcher(text).find()) {
            return false;
        }
        if (isCard(account)) {
            return row.amount().signum() > 0;
        }
        // Sem nenhum cartão cadastrado, o pagamento é a única despesa que o Nummia conhece.
        return row.amount().signum() < 0 && !candidates.isEmpty() && INVOICE.matcher(text).find();
    }

    /** Pagamento de fatura visto na conta do banco, haja ou não cartão cadastrado. */
    static boolean isInvoicePayment(String description) {
        String text = StatementParser.normalize(description);
        return !NOT_CARD.matcher(text).find() && PAYMENT.matcher(text).find() && INVOICE.matcher(text).find();
    }

    /** A outra conta: a citada na descrição, a única possível ou a usada da última vez; senão, nulo. */
    UUID counterpart(StatementParser.Row row) {
        String text = " " + StatementParser.normalize(row.description()) + " ";
        List<FinancialAccount> named = candidates.stream()
                .filter(a -> mentions(text, a.getName()) || mentions(text, a.getInstitution())).toList();
        if (named.size() == 1) return named.getFirst().getId();
        if (candidates.size() == 1) return candidates.getFirst().getId();
        for (Transaction t : pastTransfers) {
            FinancialAccount other = t.getAccount().getId().equals(account.getId())
                    ? t.getDestinationAccount() : t.getAccount();
            if (candidates.stream().anyMatch(c -> c.getId().equals(other.getId()))) {
                return other.getId();
            }
        }
        return null;
    }

    private static boolean mentions(String text, String name) {
        String n = StatementParser.normalize(name);
        return n.length() >= 3 && text.contains(" " + n + " ");
    }

    private static boolean isCard(FinancialAccount a) {
        return a.getType() == AccountType.CREDIT_CARD;
    }
}
