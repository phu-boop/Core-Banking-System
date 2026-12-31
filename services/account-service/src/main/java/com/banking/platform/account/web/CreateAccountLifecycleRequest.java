package com.banking.platform.account.web;

import com.banking.platform.account.domain.AccountLifecycleAction;
import java.util.UUID;

public record CreateAccountLifecycleRequest(
        UUID accountId,
        UUID branchId,
        AccountLifecycleAction action,
        String reason) {}
