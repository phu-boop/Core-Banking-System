package com.banking.platform.account.web;

import com.banking.platform.account.domain.AccountOpeningDecisionType;

public record AccountOpeningDecisionRequest(
        AccountOpeningDecisionType decision,
        String reason) {
}
