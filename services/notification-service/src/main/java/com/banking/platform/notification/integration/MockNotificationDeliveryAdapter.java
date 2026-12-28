package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.port.out.NotificationDeliveryPort;
import com.banking.platform.notification.application.port.out.NotificationDeliveryPort.DeliveryResult;
import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationStatus;
import org.springframework.stereotype.Component;

@Component("mockNotificationDeliveryAdapter")
public class MockNotificationDeliveryAdapter implements NotificationDeliveryPort {
    @Override
    public DeliveryResult deliver(NotificationRecord notification) {
        if ("FAIL".equalsIgnoreCase(notification.templateCode())) {
            return new DeliveryResult(
                    NotificationStatus.FAILED, null, "MOCK_DELIVERY_FAILED");
        }
        return new DeliveryResult(
                NotificationStatus.DELIVERED,
                "mock-" + notification.notificationId(),
                null);
    }
}
