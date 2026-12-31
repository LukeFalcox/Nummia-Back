package com.devfalco.nummia.transaction.importer;

import com.devfalco.nummia.investment.pluggy.PluggyClient;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Lançamento da Pluggy no formato do Nummia.
 *
 * @param amount     positivo = entrou (ou abateu a fatura); negativo = saiu (ou compra no cartão)
 * @param merchant   loja ou pessoa, quando a descrição a separa ("Compra no débito|PADARIA")
 * @param samePerson pagador e recebedor têm o mesmo CPF
 */
record BankFeedRow(String id, LocalDate date, String description, String merchant, BigDecimal amount,
                   boolean pending, String categoryId, boolean samePerson) {

    private static final ZoneId SAO_PAULO = ZoneId.of("America/Sao_Paulo");

    /** Começo do código da categoria da Pluggy -> categoria padrão do Nummia. O mais específico vem antes. */
    private static final Map<String, String> CATEGORY_HINTS = new java.util.LinkedHashMap<>();

    static {
        CATEGORY_HINTS.put("0306", "Investimentos");
        CATEGORY_HINTS.put("0101", "Salário");
        CATEGORY_HINTS.put("0701", "Contas e serviços");
        CATEGORY_HINTS.put("0702", "Educação");
        CATEGORY_HINTS.put("0703", "Saúde");
        CATEGORY_HINTS.put("0704", "Lazer");
        CATEGORY_HINTS.put("08", "Compras");
        CATEGORY_HINTS.put("0901", "Lazer");
        CATEGORY_HINTS.put("09", "Assinaturas");
        CATEGORY_HINTS.put("10", "Alimentação");
        CATEGORY_HINTS.put("11", "Alimentação");
        CATEGORY_HINTS.put("12", "Lazer");
        CATEGORY_HINTS.put("15", "Contas e serviços");
        CATEGORY_HINTS.put("16", "Contas e serviços");
        CATEGORY_HINTS.put("1702", "Contas e serviços");
        CATEGORY_HINTS.put("17", "Moradia");
        CATEGORY_HINTS.put("18", "Saúde");
        CATEGORY_HINTS.put("19", "Transporte");
        CATEGORY_HINTS.put("21", "Lazer");
    }

    /** Nulo se o lançamento não serve: sem valor, sem data ou em outra moeda sem conversão. */
    static BankFeedRow from(PluggyClient.Transaction t, String accountCurrency) {
        if (t.id() == null || t.type() == null) return null;
        LocalDate date = parseDate(t.date());
        String currency = accountCurrency == null ? "BRL" : accountCurrency;
        BigDecimal value = t.amountInAccountCurrency() != null ? t.amountInAccountCurrency()
                : t.currencyCode() == null || t.currencyCode().equals(currency) ? t.amount() : null;
        if (date == null || value == null) return null;
        value = value.abs().setScale(2, RoundingMode.HALF_UP);
        if (value.signum() == 0) return null;
        String raw = HtmlUtils.htmlUnescape(t.description() == null ? "" : t.description());
        int bar = raw.indexOf('|');
        String merchant = bar < 0 ? raw : raw.substring(bar + 1);
        String description = raw.replaceAll("\\s*\\|\\s*", " - ").replaceAll("\\s+", " ").trim();
        if (description.isEmpty()) description = "Lançamento do banco";
        if (description.length() > 160) description = description.substring(0, 160).trim();
        return new BankFeedRow(t.id(), date, description, merchant.replaceAll("\\s+", " ").trim(),
                "CREDIT".equals(t.type()) ? value : value.negate(), "PENDING".equals(t.status()), t.categoryId(),
                samePerson(t.paymentData()));
    }

    StatementParser.Row asRow() {
        return new StatementParser.Row(date, description, amount);
    }

    boolean hasCategory(String prefix) {
        return categoryId != null && categoryId.startsWith(prefix);
    }

    String categoryHint() {
        if (categoryId == null) return null;
        for (var e : CATEGORY_HINTS.entrySet()) {
            if (categoryId.startsWith(e.getKey())) return e.getValue();
        }
        return null;
    }

    /** As datas vêm em UTC. Meia-noite exata é uma data sem hora: converter a jogaria para o dia anterior. */
    static LocalDate parseDate(String iso) {
        if (iso == null || iso.length() < 10) return null;
        try {
            if (iso.length() == 10) return LocalDate.parse(iso);
            Instant instant = OffsetDateTime.parse(iso).toInstant();
            var utc = instant.atOffset(ZoneOffset.UTC);
            return utc.toLocalTime().equals(LocalTime.MIDNIGHT) ? utc.toLocalDate()
                    : instant.atZone(SAO_PAULO).toLocalDate();
        } catch (DateTimeException e) {
            return null;
        }
    }

    private static boolean samePerson(PluggyClient.PaymentData p) {
        if (p == null || p.payer() == null || p.receiver() == null) return false;
        String from = cpf(p.payer().documentNumber());
        return from != null && from.equals(cpf(p.receiver().documentNumber()));
    }

    private static String cpf(PluggyClient.Document d) {
        if (d == null || d.value() == null) return null;
        String digits = d.value().replaceAll("\\D", "");
        return digits.length() == 11 ? digits : null;
    }
}
