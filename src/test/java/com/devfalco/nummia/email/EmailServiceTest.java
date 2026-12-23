package com.devfalco.nummia.email;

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
