package pt.uportalegre.estgd.ei.es.projeto.domain;

import jakarta.persistence.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table (name = "notification")
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column (nullable = false)
    private String subject;

    @Column (nullable = false, columnDefinition = "TEXT")
    private String content;

    @ElementCollection
    @CollectionTable(
            name = "notification_recipient",
            joinColumns = @JoinColumn(name = "notification_id")
    )
    private List<Recipient> recipients = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "sent_at")
    private LocalDateTime sentAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationStatus status = NotificationStatus.PENDING;

    @Column(name = "message_id")
    private String messageId;

    @ElementCollection
    @CollectionTable(
            name = "notification_retry_recipient",
            joinColumns = @JoinColumn(name = "notification_id")
    )
    private Set<Recipient> retryRecipients = new HashSet<>();

    @Column(name = "next_attempt_at")
    private LocalDateTime nextAttemptAt;

    protected Notification() {

    }

    public Notification(String subject, String content, List<Recipient> recipients) {
        this.subject = subject;
        this.content = content;
        this.createdAt = LocalDateTime.now();

        this.recipients = new ArrayList<>(recipients);
    }

    public long getId() {
        return id;
    }

    public String getSubject() {
        return subject;
    }

    public String getContent() {
        return content;
    }

    public List<Recipient> getRecipients() {
        return List.copyOf(recipients);
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getSentAt() {
        return sentAt;
    }

    public NotificationStatus getStatus() {
        return status;
    }

    public void markAsSent() {
        status = NotificationStatus.SENT;
        sentAt = LocalDateTime.now();

        retryRecipients.clear();
        nextAttemptAt = null;
    }

    public void markAsFailed() {
        this.status = NotificationStatus.FAILED;
    }

    public String getMessageId() {
        return messageId;
    }

    public void setMessageId(String messageId) {
        this.messageId = messageId;
    }

    public List<Recipient> getRecipientsForNextAttempt() {
        // Sem reenvio seletivo agendado, usa a lista do envio inicial.
        return retryRecipients.isEmpty()
                ? getRecipients()
                : List.copyOf(retryRecipients);
    }

    public LocalDateTime getNextAttemptAt() {
        return nextAttemptAt;
    }

    public void scheduleRetry(String address, LocalDateTime when) {
        Recipient recipient = new Recipient(address);

        if (!recipients.contains(recipient)) {
            throw new IllegalArgumentException(
                    "Destinatário não pertence à notificação"
            );
        }

        retryRecipients.add(recipient);
        status = NotificationStatus.PENDING;

        // Todos os destinatários agendados terão o tempo de espera.
        if (nextAttemptAt == null || when.isAfter(nextAttemptAt)) {
            nextAttemptAt = when;
        }
    }

    public void postponeUntil(LocalDateTime when) {
        nextAttemptAt = when;
    }
}