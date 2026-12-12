package pt.uportalegre.estgd.ei.es.projeto.services.delivery;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.mail.MailSendException;
import org.springframework.stereotype.Service;

import pt.uportalegre.estgd.ei.es.projeto.domain.Notification;
import pt.uportalegre.estgd.ei.es.projeto.domain.Recipient;
import pt.uportalegre.estgd.ei.es.projeto.services.NotificationService;

import java.util.List;

@Service
@Profile("simulate-mail")
public class SimulatedEmailSender implements NotificationSender {

    @Autowired
    private NotificationService service;

    @Value("${notifications.simulated-failures:0}")
    private int simulatedFailures;

    @Override
    public String send(Notification notification, List<Recipient> targetRecipients) {
        long attemptCount = service.countAttempts(notification.getId());

        if (attemptCount < simulatedFailures) {
            throw new MailSendException("Falha de envio simulada");
        }

        // Sucesso
        return null;
    }
}