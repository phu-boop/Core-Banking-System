package com.banking.platform.notification.integration;

import com.banking.platform.notification.application.OtpNotificationService;
import com.banking.platform.notification.domain.UserRegistrationOtpEvent;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "notification.kafka.enabled", havingValue = "true",
        matchIfMissing = true)
public class UserRegistrationOtpEventListener {

    private final ObjectMapper objectMapper;
    private final OtpNotificationService otpNotificationService;

    public UserRegistrationOtpEventListener(ObjectMapper objectMapper,
                                             OtpNotificationService otpNotificationService) {
        this.objectMapper = objectMapper;
        this.otpNotificationService = otpNotificationService;
    }

    @KafkaListener(
            topics = "${notification.registration-otp.kafka.topic:banking.user-registration.otp.v1}")
    public void receive(String payload) {
        UserRegistrationOtpEvent event;
        try {
            event = objectMapper.readValue(payload, UserRegistrationOtpEvent.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Invalid UserRegistrationOtp event payload",
                    exception);
        }
        otpNotificationService.recordAndSendOtp(event);
    }
}
