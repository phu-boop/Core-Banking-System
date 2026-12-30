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
        // EMAIL REGISTRATION_OTP must fail visibly when mail is disabled so operators
        // know the OTP was not actually delivered (closes F-14 false-positive).
        if ("EMAIL".equals(notification.channel())
                && "REGISTRATION_OTP".equals(notification.templateCode())) {
            return new DeliveryResult(
                    NotificationStatus.FAILED, null, "MOCK_MAIL_DISABLED");
        }
        // All other templates keep the existing stub-delivered behaviour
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
