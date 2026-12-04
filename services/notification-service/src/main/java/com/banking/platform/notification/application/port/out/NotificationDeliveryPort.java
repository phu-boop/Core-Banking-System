package com.banking.platform.notification.application.port.out;

import com.banking.platform.notification.domain.NotificationRecord;
import com.banking.platform.notification.domain.NotificationStatus;

public interface NotificationDeliveryPort {
    DeliveryResult deliver(NotificationRecord notification);

    record DeliveryResult(NotificationStatus status, String providerReference,
                          String errorCode) {
    }
}
