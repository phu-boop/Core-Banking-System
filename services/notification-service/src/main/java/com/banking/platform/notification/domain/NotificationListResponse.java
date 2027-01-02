package com.banking.platform.notification.domain;

import java.util.List;

public record NotificationListResponse(
        List<NotificationRecord> items,
        int page,
        int size,
        long total) {}
