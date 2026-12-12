package pt.uportalegre.estgd.ei.es.projeto.services.delivery;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import pt.uportalegre.estgd.ei.es.projeto.domain.Notification;
import pt.uportalegre.estgd.ei.es.projeto.domain.Recipient;

import java.util.List;
import java.util.UUID;

@Service
@Profile("!simulate-mail")
public class EmailSender implements NotificationSender {

    private final JavaMailSender mailSender;
    private final String from;

    public EmailSender(
            JavaMailSender mailSender,
            @Value("${spring.mail.username}") String from) {

        this.mailSender = mailSender;
        this.from = from;
    }

    @Override
    public String send(Notification notification) {

        MimeMessage message = mailSender.createMimeMessage();
        String messageId;

        String[] recipients = notification.getRecipientsForNextAttempt().stream()
                .map(Recipient::getAddress)
                .toArray(String[]::new);

        if (recipients.length == 0) {
            throw new IllegalArgumentException(
                    "É necessário indicar pelo menos um destinatário"
            );
        }

        try {
            message.setFrom(from);

            message.setRecipients(Message.RecipientType.TO,
                    String.join(",", recipients));

            message.setSubject(notification.getSubject(), "UTF-8");
            message.setText(notification.getContent(), "UTF-8");

            message.saveChanges();

            // Gera um message-id único (timestamp + uuid)
            messageId = "<"
                    + System.currentTimeMillis()
                    + "." + UUID.randomUUID()
                    + "@es-lei-upp.pt>";
            message.setHeader("Message-ID", messageId);

        }
        catch (MessagingException e) {
            throw new MailPreparationException("Não foi possível preparar o email", e);
        }

        mailSender.send(message);
        return messageId;
    }
}
