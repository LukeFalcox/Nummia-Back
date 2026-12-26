package com.devfalco.nummia.email;

import com.devfalco.nummia.analysis.dto.CategoryComparison;
import com.devfalco.nummia.analysis.dto.PeriodComparison;
import com.devfalco.nummia.support.IntegrationTest;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailServiceTest extends IntegrationTest {

    @MockitoBean
    JavaMailSender sender;
    @Autowired
    EmailService emails;

    @BeforeEach
    void newMessage() {
        when(sender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    @Test
    void welcomeUsesTheFirstNameAndGoesToTheContactAddressWhenAnswered() throws Exception {
        emails.sendWelcome("ana@exemplo.com", "Ana <b>Souza", "https://nummia.app.br/dashboard?a=1&b=2");
        MimeMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Sua conta no Nummia está pronta");
        assertThat(message.getReplyTo()[0].toString()).isEqualTo("contato@nummia.app.br");
        assertThat(html(message)).contains("Olá, Ana!").contains("dashboard?a=1&amp;b=2").doesNotContain("Souza");
    }

    @Test
    void reminderTellsWhetherTheServerAcceptedIt() throws Exception {
        assertThat(remind()).isTrue();
        assertThat(html(sent())).contains("Olá, Ana!").contains("https://nummia.app.br/configuracoes");
        doThrow(new MailSendException("fora do ar")).when(sender).send(any(MimeMessage.class));
        assertThat(remind()).isFalse();
    }

    @Test
    void monthlyReportShowsTotalsAndWhatRose() throws Exception {
        assertThat(report("5000", "3200.50", "3000",
                category("Mercado <b>", "900", "600", CategoryComparison.Trend.UP),
                category("Lazer", "102", "100", CategoryComparison.Trend.STABLE),
                category("Saúde", "50", "200", CategoryComparison.Trend.DOWN))).isTrue();
        MimeMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Seu resumo de dezembro de 2026");
        assertThat(html(message)).contains("Receitas: R$ 5.000,00")
                .contains("Despesas: R$ 3.200,50 (R$ 200,50 a mais que no m")
                .contains("Sobrou: R$ 1.799,50")
                .contains("Mercado &lt;b&gt;: R$ 300,00 a mais, total de R$ 900,00")
                .contains("relatorios?mes=2026-12&amp;utm_source=email")
                .doesNotContain("Lazer").doesNotContain("Saúde");
    }

    @Test
    void monthlyReportWithoutIncomeOrPreviousMonthHidesWhatCannotBeCompared() throws Exception {
        report("0", "80", "0", category("Lazer", "80", "0", CategoryComparison.Trend.NEW));
        assertThat(html(sent())).contains("Despesas: R$ 80,00<")
                .doesNotContain("Receitas").doesNotContain("Faltou").doesNotContain("mais subiu");
    }

    @Test
    void b3ReminderLinksToTheImportAndToTheSettings() throws Exception {
        assertThat(emails.sendB3ImportReminder("ana@exemplo.com", "Ana Souza",
                "https://nummia.app.br/investimentos?importar=b3&utm_source=email",
                "https://nummia.app.br/configuracoes")).isTrue();
        MimeMessage message = sent();
        assertThat(message.getSubject()).isEqualTo("Hora de atualizar seus investimentos");
        assertThat(html(message)).contains("Olá, Ana!").contains("Posição").contains("Movimentação")
                .contains("https://nummia.app.br/investimentos?importar=b3&amp;utm_source=email")
                .contains("https://nummia.app.br/configuracoes");
    }

    private boolean report(String income, String expense, String previousExpense, CategoryComparison... categories) {
        YearMonth month = YearMonth.of(2026, 12);
        return emails.sendMonthlyReport("ana@exemplo.com", "Ana Souza",
                new PeriodComparison(month, month.minusMonths(1), new BigDecimal(income), BigDecimal.ZERO,
                        new BigDecimal(expense), new BigDecimal(previousExpense), null, List.of(categories)),
                "https://nummia.app.br/relatorios?mes=2026-12&utm_source=email", "https://nummia.app.br/configuracoes");
    }

    private static CategoryComparison category(String name, String current, String previous,
                                               CategoryComparison.Trend trend) {
        BigDecimal now = new BigDecimal(current);
        BigDecimal before = new BigDecimal(previous);
        return new CategoryComparison(UUID.randomUUID(), name, null, now, before, now.subtract(before), null, trend);
    }

    private boolean remind() {
        return emails.sendFirstExpenseReminder("ana@exemplo.com", "Ana Souza", "https://nummia.app.br/dashboard",
                "https://nummia.app.br/configuracoes");
    }

    /** O envio de boas-vindas é assíncrono. */
    private MimeMessage sent() {
        ArgumentCaptor<MimeMessage> message = ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender, timeout(5000)).send(message.capture());
        return message.getValue();
    }

    private static String html(MimeMessage message) throws Exception {
        message.saveChanges();
        String html = find(message.getContent());
        return html;
    }

    private static String find(Object content) throws Exception {
        if (content instanceof jakarta.mail.Multipart parts) {
            for (int i = 0; i < parts.getCount(); i++) {
                var part = parts.getBodyPart(i);
                String found = part.isMimeType("text/html") ? (String) part.getContent() : find(part.getContent());
                if (found != null) return found;
            }
        }
        return null;
    }
}
