package pt.uportalegre.estgd.ei.es.projeto.services;

import jakarta.mail.*;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.InternetHeaders;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pt.uportalegre.estgd.ei.es.projeto.domain.DeliveryAttempt;
import pt.uportalegre.estgd.ei.es.projeto.domain.Notification;
import pt.uportalegre.estgd.ei.es.projeto.repositories.DeliveryAttemptRepository;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Optional;

@Service
public class BounceProcessor {

    private static final Logger logger =
            LoggerFactory.getLogger(BounceProcessor.class);

    @Autowired
    private DeliveryAttemptRepository attemptRepository;

    @Value("${notifications.max-attempts:3}")
    private int maxAttempts;

    @Value("${notifications.retry-delay-ms:60000}")
    private long retryDelayMs;

    private enum RetryDecision {
        RETRY,
        WAIT,
        DO_NOT_RETRY,
        MANUAL_REVIEW
    }

    private RetryDecision decideRetry(
            Multipart parts,
            String recipient,
            String diagnostic,
            boolean singleRecipient
    ) throws MessagingException, IOException {

        // Procura o estado estruturado deste destinatário.
        for (int i = 0; i < parts.getCount(); i++) {
            BodyPart part = parts.getBodyPart(i);

            if (!part.isMimeType("message/delivery-status")) {
                continue;
            }

            byte[] bytes;
            try (InputStream stream = part.getInputStream()) {
                bytes = stream.readAllBytes();
            }

            ByteArrayInputStream input = new ByteArrayInputStream(bytes);

            while (input.available() > 0) {
                InternetHeaders headers = new InternetHeaders(input);

                String reportedRecipient =
                        headers.getHeader("Original-Recipient", null);

                if (reportedRecipient == null) {
                    reportedRecipient =
                            headers.getHeader("Final-Recipient", null);
                }

                if (reportedRecipient == null) {
                    continue;
                }

                // O formato habitual é: rfc822; ana@example.com
                int separator = reportedRecipient.indexOf(';');

                if (separator < 0
                        || !"rfc822".equalsIgnoreCase(
                        reportedRecipient.substring(0, separator).trim())) {
                    continue;
                }

                String address =
                        reportedRecipient.substring(separator + 1).trim();

                if (!recipient.equalsIgnoreCase(address)) {
                    continue;
                }

                String action = headers.getHeader("Action", null);
                String status = headers.getHeader("Status", null);

                if (action != null) {
                    action = action.trim();
                }

                if ("delayed".equalsIgnoreCase(action)) {
                    return RetryDecision.WAIT;
                }

                if ("failed".equalsIgnoreCase(action) && status != null) {
                    status = status.trim();

                    if (status.matches("4\\.\\d{1,3}\\.\\d{1,3}")) {
                        return RetryDecision.RETRY;
                    }

                    if (status.matches("5\\.\\d{1,3}\\.\\d{1,3}")) {
                        return RetryDecision.DO_NOT_RETRY;
                    }
                }

                return RetryDecision.MANUAL_REVIEW;
            }
        }

        // Alternativa específica para o exemplo Gmail com Null MX.
        String text = diagnostic.toLowerCase(Locale.ROOT);
        int at = recipient.lastIndexOf('@');

        if (singleRecipient && at >= 0) {
            String domain = recipient.substring(at + 1)
                    .toLowerCase(Locale.ROOT);

            if (text.contains("returned null mx")
                    && text.contains("the domain " + domain + " ")) {
                return RetryDecision.DO_NOT_RETRY;
            }
        }

        return RetryDecision.MANUAL_REVIEW;
    }

    @Transactional(rollbackFor = Exception.class)
    public void process(MimeMessage message)
            throws MessagingException, IOException {

        ContentType type = new ContentType(message.getContentType());

        if (!type.match("multipart/report")
                || !"delivery-status".equalsIgnoreCase(
                type.getParameter("report-type"))) {
            return;
        }

        String originalId = message.getHeader("In-Reply-To", null);
        String failedRecipients =
                message.getHeader("X-Failed-Recipients", ",");

        if (originalId == null || originalId.isBlank()
                || failedRecipients == null || failedRecipients.isBlank()) {
            return;
        }

        Optional<DeliveryAttempt> optional = attemptRepository.findByMessageId(originalId.trim());

        if (optional.isEmpty()) {
            logger.debug("Tentativa não encontrada para {}", originalId);
            return;
        }

        DeliveryAttempt attempt = optional.get();

        Multipart parts = (Multipart) message.getContent();

        String diagnostic = parts.getCount() > 0
                ? readText(parts.getBodyPart(0))
                : "";

        if (diagnostic.isBlank()) {
            diagnostic = "Sem diagnóstico em texto simples";
        }

        InternetAddress[] failedAddresses =
                InternetAddress.parse(failedRecipients);

        boolean changed = false;

        Notification notification = attempt.getNotification();

        boolean canRetry =
                attemptRepository.countByNotificationId(notification.getId()) < maxAttempts;

        for (InternetAddress address : failedAddresses) {

            String recipient = attempt.getNotification().getRecipients().stream()
                    .map(r -> r.getAddress())
                    .filter(r -> r.equalsIgnoreCase(address.getAddress()))
                    .findFirst()
                    .orElse(null);

            if (recipient == null) {
                continue;
            }

            RetryDecision decision = decideRetry(
                    parts,
                    recipient,
                    diagnostic,
                    failedAddresses.length == 1
            );

            if (decision == RetryDecision.RETRY
                    && canRetry
                    && attempt.registerRetry(recipient)) {

                notification.scheduleRetry(
                        recipient,
                        LocalDateTime.now().plus(Duration.ofMillis(retryDelayMs))
                );

                changed = true;

                logger.info(
                        "Reenvio agendado para {} na notificação {}",
                        recipient,
                        notification.getId()
                );
            }

            if (attempt.recordDeliveryFailure(recipient, diagnostic)) {
                changed = true;
            }

            logger.info(
                    "Tentativa {} | Destinatário: {} | Decisão: {}",
                    attempt.getId(),
                    recipient,
                    decision
            );
        }

        if (changed) {
            attemptRepository.save(attempt);
        }
    }

    // Procura o texto na parte explicativa do bounce.
    // O Jakarta Mail trata a descodificação do conteúdo.
    private String readText(Part part)
            throws MessagingException, IOException {

        if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) {
            return "";
        }

        if (part.isMimeType("text/plain")) {
            return (String) part.getContent();
        }

        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();

            for (int i = 0; i < multipart.getCount(); i++) {
                String text = readText(multipart.getBodyPart(i));

                if (!text.isBlank()) {
                    return text;
                }
            }
        }

        return "";
    }
}