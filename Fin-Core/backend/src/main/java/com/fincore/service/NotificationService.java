package com.fincore.service;

import com.fincore.domain.*;
import com.fincore.repository.NotificationRepository;
import com.fincore.repository.UserRepository;
import com.fincore.web.FinanceException;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {
    public static final String TOPIC = "fincore.notifications";

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final SandboxEmailGateway emailGateway;
    private final ObjectProvider<KafkaTemplate<String, Object>> kafkaTemplate;

    @Value("${fincore.kafka.enabled:false}")
    private boolean kafkaEnabled;

    @Transactional
    public Notification notify(User recipient, NotificationType type, String title, String message,
                               String reference, NotificationChannel channel) {
        Notification notification = notificationRepository.save(Notification.builder()
                .recipient(recipient)
                .type(type)
                .channel(channel)
                .status(NotificationStatus.SENT)
                .title(title)
                .message(message)
                .reference(reference)
                .readFlag(false)
                .build());
        if (channel == NotificationChannel.BOTH || channel == NotificationChannel.EMAIL) {
            emailGateway.send(recipient.getEmail(), title, message);
        }
        if (kafkaEnabled) {
            KafkaTemplate<String, Object> template = kafkaTemplate.getIfAvailable();
            if (template != null) {
                try {
                    template.send(TOPIC, recipient.getUsername(), new NotificationEvent(
                            notification.getId().toString(), recipient.getUsername(), type.name(), title, message));
                } catch (Exception exception) {
                    emailGateway.logDeliveryFailure("Kafka", exception.getMessage());
                }
            }
        }
        return notification;
    }

    public void notifyTransaction(FinancialTransaction transaction) {
        BankAccount account = transaction.getSourceAccount() != null
                ? transaction.getSourceAccount() : transaction.getTargetAccount();
        if (account == null || account.getCustomer() == null || account.getCustomer().getUser() == null) {
            return;
        }
        String message = String.format("%s of %s %s posted. Reference %s.", transaction.getType(),
                transaction.getCurrency(), transaction.getAmount(), transaction.getReference());
        notify(account.getCustomer().getUser(), NotificationType.TRANSACTION, "Transaction " + transaction.getReference(),
                message, transaction.getReference(), NotificationChannel.IN_APP);
    }

    public void notifyRole(Role role, NotificationType type, String title, String message, String reference) {
        for (User user : userRepository.findByRole(role)) {
            notify(user, type, title, message, reference, NotificationChannel.IN_APP);
        }
    }

    public List<Notification> list(UUID userId) {
        return notificationRepository.findByRecipientIdOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public void markRead(UUID notificationId, UUID userId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> FinanceException.notFound("Notification not found"));
        if (!notification.getRecipient().getId().equals(userId)) {
            throw FinanceException.forbidden("Notification belongs to another user");
        }
        notification.setReadFlag(true);
        notificationRepository.save(notification);
    }

    public record NotificationEvent(String id, String username, String type, String title, String message) {
    }
}
