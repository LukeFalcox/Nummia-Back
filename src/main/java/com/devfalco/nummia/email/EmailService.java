package com.devfalco.nummia.email;

import com.devfalco.nummia.analysis.dto.CategoryComparison;
import com.devfalco.nummia.analysis.dto.PeriodComparison;
import com.devfalco.nummia.common.Money;
import com.devfalco.nummia.common.Periods;
import com.devfalco.nummia.config.NummiaProperties;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Envio de e-mails transacionais. Usa SMTP quando configurado ({@code spring.mail.host});
 * caso contrário, não envia nada e, se {@code nummia.mail.log-links=true}, escreve o
 * conteúdo no log (desenvolvimento).
 *
 * <p>O envio é assíncrono: a resposta da API não espera o servidor de e-mail, o que também
 * evita que o tempo de resposta revele se um e-mail está cadastrado.
 */
@Slf4j
@Service
public class EmailService {

    private final ObjectProvider<JavaMailSender> mailSender;
    private final NummiaProperties.Mail config;

    public EmailService(ObjectProvider<JavaMailSender> mailSender, NummiaProperties properties) {
        this.mailSender = mailSender;
        this.config = properties.mail();
    }

    @Async
    public void sendPasswordReset(String to, String name, String link, Duration validity) {
        String minutes = String.valueOf(validity.toMinutes());
        String subject = "Redefinição de senha - Nummia";
        String text = """
                Olá, %s!

                Recebemos um pedido para redefinir a senha da sua conta na Nummia.
                Para criar uma nova senha, acesse o link abaixo (válido por %s minutos):

                %s

                Se você não fez esse pedido, ignore este e-mail. Sua senha continua a mesma.
                """.formatted(name, minutes, link);
        String safeName = HtmlUtils.htmlEscape(name);
        String safeLink = HtmlUtils.htmlEscape(link);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Redefinição de senha</h2>
                  <p>Olá, %s!</p>
                  <p>Recebemos um pedido para redefinir a senha da sua conta na Nummia.</p>
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Criar nova senha
                    </a>
                  </p>
                  <p style="font-size:13px;color:#475569">O link é válido por %s minutos e só pode ser usado uma vez.
                  Se você não fez esse pedido, ignore este e-mail. Sua senha continua a mesma.</p>
                </div>
                """.formatted(safeName, safeLink, minutes);
        send(to, subject, text, html);
    }

    @Async
    public void sendHouseholdInvite(String to, String ownerName, String link, Duration validity) {
        String days = String.valueOf(validity.toDays());
        String subject = ownerName + " convidou você para a conta família no Nummia";
        String text = """
                Olá!

                %s convidou você para organizar as finanças juntos no Nummia: as mesmas contas,
                cartões, metas e contas a pagar, cada um lançando do seu celular.

                Para aceitar, acesse o link abaixo (válido por %s dias). Se ainda não tem conta,
                crie uma com este mesmo e-mail:

                %s

                Se você não esperava este convite, é só ignorar este e-mail.
                """.formatted(ownerName, days, link);
        String safeName = HtmlUtils.htmlEscape(ownerName);
        String safeLink = HtmlUtils.htmlEscape(link);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Convite para a conta família</h2>
                  <p><strong>%s</strong> convidou você para organizar as finanças juntos no Nummia:
                  as mesmas contas, cartões, metas e contas a pagar.</p>
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Ver o convite
                    </a>
                  </p>
                  <p style="font-size:13px;color:#475569">O convite vale por %s dias. Se ainda não tem conta,
                  crie uma com este mesmo e-mail. Se você não esperava este convite, ignore este e-mail.</p>
                </div>
                """.formatted(safeName, safeLink, days);
        send(to, subject, text, html);
    }

    /** Boas-vindas logo depois do cadastro, com um convite para lançar o primeiro gasto. */
    @Async
    public void sendWelcome(String to, String name, String link) {
        String firstName = firstName(name);
        String subject = "Sua conta no Nummia está pronta";
        String text = """
                Olá, %s!

                Sua conta no Nummia está pronta. Para começar, você só precisa responder uma pergunta:
                qual foi seu último gasto?

                Leva menos de um minuto, e não precisa cadastrar banco nem cartão antes:

                %s

                Se preferir, importe o extrato do seu banco (arquivo OFX ou CSV) e os lançamentos entram de uma vez.

                Ficou com alguma dúvida? É só responder este e-mail.
                """.formatted(firstName, link);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Sua conta está pronta</h2>
                  <p>Olá, %s!</p>
                  <p>Para começar, você só precisa responder uma pergunta: <strong>qual foi seu último gasto?</strong></p>
                  <p>Leva menos de um minuto, e não precisa cadastrar banco nem cartão antes.</p>
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Lançar meu último gasto
                    </a>
                  </p>
                  <p>Se preferir, importe o extrato do seu banco (arquivo OFX ou CSV) e os lançamentos entram de uma vez.</p>
                  <p style="font-size:13px;color:#475569">Ficou com alguma dúvida? É só responder este e-mail.</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(firstName), HtmlUtils.htmlEscape(link));
        send(to, subject, text, html);
    }

    /**
     * Lembrete para quem criou a conta e ainda não lançou nada. É síncrono para que o
     * agendador só marque como enviado o que o servidor de e-mail aceitou.
     *
     * @return {@code true} se o servidor de e-mail aceitou a mensagem
     */
    public boolean sendFirstExpenseReminder(String to, String name, String link, String settingsLink) {
        String firstName = firstName(name);
        String subject = "Qual foi seu último gasto?";
        String text = """
                Olá, %s!

                Você criou sua conta no Nummia, mas ainda não lançou nenhum gasto.

                Que tal começar pelo mais recente? Pode ser o almoço, o mercado ou o ônibus.
                Basta dizer quanto foi e com o quê:

                %s

                Se alguma coisa atrapalhou, responda este e-mail contando o que foi. A gente lê todas as respostas.

                Este é o único lembrete que enviamos sobre isso. Para não receber outros avisos,
                desligue as notificações em: %s
                """.formatted(firstName, link, settingsLink);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Qual foi seu último gasto?</h2>
                  <p>Olá, %s!</p>
                  <p>Você criou sua conta no Nummia, mas ainda não lançou nenhum gasto.</p>
                  <p>Que tal começar pelo mais recente? Pode ser o almoço, o mercado ou o ônibus.
                  Basta dizer quanto foi e com o quê.</p>
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Lançar meu último gasto
                    </a>
                  </p>
                  <p>Se alguma coisa atrapalhou, responda este e-mail contando o que foi. A gente lê todas as respostas.</p>
                  <p style="font-size:13px;color:#475569">Este é o único lembrete que enviamos sobre isso. Para não receber
                  outros avisos, desligue as notificações nas <a href="%s" style="color:#475569">configurações</a>.</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(firstName), HtmlUtils.htmlEscape(link),
                HtmlUtils.htmlEscape(settingsLink));
        return send(to, subject, text, html);
    }

    /**
     * Resumo do mês anterior, com link para a tela Relatórios. É síncrono para que o agendador só
     * marque como enviado o que o servidor de e-mail aceitou.
     *
     * @return {@code true} se o servidor de e-mail aceitou a mensagem
     */
    public boolean sendMonthlyReport(String to, String name, PeriodComparison report, String link,
                                     String settingsLink) {
        String firstName = firstName(name);
        String month = Periods.format(report.currentMonth());
        String subject = "Seu resumo de " + month;
        List<String> totals = monthTotals(report);
        List<String> rises = categoriesThatRose(report);

        String text = """
                Olá, %s!

                Seu mês de %s no Nummia:

                %s
                %s
                Veja o relatório completo, com a evolução dos últimos 12 meses e o PDF:

                %s

                Você recebe este resumo uma vez por mês. Para não receber mais avisos, desligue as
                notificações em: %s
                """.formatted(firstName, month, bullets(totals),
                rises.isEmpty() ? "" : "\nO que mais subiu em relação ao mês anterior:\n\n" + bullets(rises) + "\n",
                link, settingsLink);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Seu resumo de %s</h2>
                  <p>Olá, %s! Este foi o seu mês no Nummia:</p>
                  %s
                  %s
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Ver o relatório completo
                    </a>
                  </p>
                  <p>Nele você encontra os gastos fora do padrão, a evolução dos últimos 12 meses e o PDF.</p>
                  <p style="font-size:13px;color:#475569">Você recebe este resumo uma vez por mês. Para não receber mais
                  avisos, desligue as notificações nas <a href="%s" style="color:#475569">configurações</a>.</p>
                </div>
                """.formatted(month, HtmlUtils.htmlEscape(firstName), htmlList(totals),
                rises.isEmpty() ? "" : "<p><strong>O que mais subiu em relação ao mês anterior</strong></p>" + htmlList(rises),
                HtmlUtils.htmlEscape(link), HtmlUtils.htmlEscape(settingsLink));
        return send(to, subject, text, html);
    }

    /**
     * Lembrete mensal para importar de novo as planilhas da B3. É síncrono para que o agendador só
     * marque como enviado o que o servidor de e-mail aceitou.
     *
     * @return {@code true} se o servidor de e-mail aceitou a mensagem
     */
    public boolean sendB3ImportReminder(String to, String name, String link, String settingsLink) {
        String firstName = firstName(name);
        String subject = "Hora de atualizar seus investimentos";
        String text = """
                Olá, %s!

                Já dá para ver os proventos do último mês no Nummia. Basta importar de novo as planilhas da B3:

                1. Entre em investidor.b3.com.br e baixe as planilhas de Posição e de Movimentação.
                2. Envie as duas no Nummia:

                %s

                Pode enviar o mesmo período outra vez: nada é contado em dobro.

                Você recebe este lembrete no máximo uma vez por mês, só quando faz tempo que não importa.
                Para não receber mais avisos, desligue as notificações em: %s
                """.formatted(firstName, link, settingsLink);
        String html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;margin:auto;color:#0f172a">
                  <h2 style="color:#047857">Hora de atualizar seus investimentos</h2>
                  <p>Olá, %s!</p>
                  <p>Já dá para ver os proventos do último mês no Nummia. Basta importar de novo as planilhas da B3:</p>
                  <ol style="padding-left:20px">
                    <li style="margin:6px 0">Entre na <a href="https://www.investidor.b3.com.br" style="color:#047857">Área do
                    Investidor da B3</a> e baixe as planilhas de <strong>Posição</strong> e de <strong>Movimentação</strong>.</li>
                    <li style="margin:6px 0">Envie as duas no Nummia.</li>
                  </ol>
                  <p style="margin:28px 0">
                    <a href="%s" style="background:#047857;color:#fff;padding:12px 20px;border-radius:8px;text-decoration:none">
                      Importar da B3
                    </a>
                  </p>
                  <p>Pode enviar o mesmo período outra vez: nada é contado em dobro.</p>
                  <p style="font-size:13px;color:#475569">Você recebe este lembrete no máximo uma vez por mês, só quando faz
                  tempo que não importa. Para não receber mais avisos, desligue as notificações nas
                  <a href="%s" style="color:#475569">configurações</a>.</p>
                </div>
                """.formatted(HtmlUtils.htmlEscape(firstName), HtmlUtils.htmlEscape(link),
                HtmlUtils.htmlEscape(settingsLink));
        return send(to, subject, text, html);
    }

    private static List<String> monthTotals(PeriodComparison report) {
        List<String> lines = new ArrayList<>();
        // Quem só lança gastos não tem receita: sem ela, "faltou dinheiro" seria um engano.
        boolean hasIncome = report.currentIncome().signum() > 0;
        if (hasIncome) {
            lines.add("Receitas: " + Money.format(report.currentIncome()));
        }
        String expense = "Despesas: " + Money.format(report.currentExpense());
        if (report.previousExpense().signum() > 0) {
            BigDecimal difference = report.currentExpense().subtract(report.previousExpense());
            expense += difference.signum() == 0 ? " (igual ao mês anterior)"
                    : " (%s a %s que no mês anterior)".formatted(Money.format(difference.abs()),
                    difference.signum() > 0 ? "mais" : "menos");
        }
        lines.add(expense);
        if (hasIncome) {
            BigDecimal result = report.currentIncome().subtract(report.currentExpense());
            lines.add(result.signum() >= 0 ? "Sobrou: " + Money.format(result)
                    : "Faltou: " + Money.format(result.negate()));
        }
        return lines;
    }

    /** Até 3 categorias; vazio quando não há mês anterior para comparar. */
    private static List<String> categoriesThatRose(PeriodComparison report) {
        if (report.previousExpense().signum() == 0) {
            return List.of();
        }
        return report.categories().stream()
                .filter(c -> c.difference().signum() > 0 && c.trend() != CategoryComparison.Trend.STABLE)
                .limit(3)
                .map(c -> "%s: %s a mais, total de %s".formatted(c.name(), Money.format(c.difference()),
                        Money.format(c.current())))
                .toList();
    }

    private static String bullets(List<String> lines) {
        return "- " + String.join("\n- ", lines);
    }

    private static String htmlList(List<String> lines) {
        return lines.stream().map(line -> "<li style=\"margin:6px 0\">" + HtmlUtils.htmlEscape(line) + "</li>")
                .collect(Collectors.joining("", "<ul style=\"padding-left:20px\">", "</ul>"));
    }

    private static String firstName(String name) {
        return name.strip().split("\\s+")[0];
    }

    /** @return {@code true} se o servidor de e-mail aceitou a mensagem */
    private boolean send(String to, String subject, String text, String html) {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (sender == null) {
            if (config.logLinks()) {
                log.info("[e-mail não enviado: SMTP não configurado] Para: {} | Assunto: {}\n{}", to, subject, text);
            } else {
                log.warn("E-mail \"{}\" não enviado: SMTP não configurado (defina SPRING_MAIL_HOST).", subject);
            }
            return false;
        }
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
            helper.setFrom(config.from());
            if (config.replyTo() != null && !config.replyTo().isBlank()) {
                helper.setReplyTo(config.replyTo());
            }
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(text, html);
            sender.send(message);
            return true;
        } catch (Exception e) {
            log.error("Falha ao enviar e-mail \"{}\": {}", subject, e.getMessage());
            return false;
        }
    }
}
