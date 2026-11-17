package pt.uportalegre.estgd.ei.es.projeto.services.delivery;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import pt.uportalegre.estgd.ei.es.projeto.domain.Notification;
import pt.uportalegre.estgd.ei.es.projeto.domain.Recipient;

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

        try {
            MimeMessageHelper helper = new MimeMessageHelper(message, "UTF-8");

            helper.setFrom(from);
            helper.setTo(
                    // Recebe a lista de destinatários e converte-a num array
                    notification.getRecipients().stream().map(Recipient::getAddress).toArray(String[]::new)
            );
            helper.setSubject(notification.getSubject());
            helper.setText(notification.getContent());

            // Prepara os cabeçalhos e gera o Message-ID.
            message.saveChanges();
            messageId = message.getMessageID();
        }
        catch (MessagingException e) {
            throw new MailPreparationException("Não foi possível preparar o email", e);
        }

        mailSender.send(message);
        return messageId;
    }
}
