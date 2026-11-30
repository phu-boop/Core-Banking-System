package com.banking.platform.identityprovisioner.web;

import com.banking.platform.identityprovisioner.application.ProvisioningException;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ProvisioningExceptionHandler {
    @ExceptionHandler(ProvisioningException.class)
    public ResponseEntity<Map<String, String>> handle(ProvisioningException exception) {
        return ResponseEntity.status(exception.status())
                .body(Map.of("code", exception.code(), "message", exception.getMessage()));
    }
}
