package pt.uportalegre.estgd.ei.es.projeto.services;

import jakarta.mail.*;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.search.HeaderTerm;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Properties;

@Service
@Profile("!simulate-mail")
@ConditionalOnProperty(
        name = "notifications.imap.enabled",
        havingValue = "true"
)
public class BounceReader {

    private static final Logger logger =
            LoggerFactory.getLogger(BounceReader.class);

    private final BounceProcessor processor;

    @Value("${notifications.imap.host}")
    private String host;

    @Value("${notifications.imap.port:993}")
    private int port;

    @Value("${notifications.imap.username}")
    private String username;

    @Value("${notifications.imap.password}")
    private String password;

    public BounceReader(BounceProcessor processor) {
        this.processor = processor;
    }

    @Scheduled(
            fixedDelayString =
                    "${notifications.imap.poll-delay-ms:60000}"
    )
    public void readBounces() {
        Properties properties = new Properties();
        properties.setProperty("mail.imaps.ssl.enable", "true");
        properties.setProperty("mail.imaps.peek", "true");
        properties.setProperty("mail.imaps.connectiontimeout", "10000");
        properties.setProperty("mail.imaps.timeout", "10000");

        Session session = Session.getInstance(properties);

        try (Store store = session.getStore("imaps")) {
            store.connect(host, port, username, password);

            try (Folder inbox = store.getFolder("INBOX")) {
                inbox.open(Folder.READ_ONLY);

                Message[] reports = inbox.search(
                        new HeaderTerm("Content-Type", "multipart/report")
                );

                for (Message report : reports) {
                    try {
                        if (report instanceof MimeMessage message) {
                            processor.process(message);
                        }
                    } catch (MessagingException | IOException
                             | RuntimeException e) {
                        logger.error("Erro ao analisar um bounce", e);
                    }
                }
            }
        } catch (MessagingException e) {
            logger.error("Erro ao consultar a caixa de correio", e);
        }
    }
}