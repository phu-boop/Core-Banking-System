package com.banking.platform.account.application;

import com.banking.platform.account.domain.AccountBalanceResponse;
import com.banking.platform.account.integration.LedgerBalance;
import com.banking.platform.account.integration.LedgerBalanceClient;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

@Service
public class AccountBalanceService {
    private final AccountService accountService;
    private final AccountAuthorizationService authorization;
    private final LedgerBalanceClient ledgerBalanceClient;

    public AccountBalanceService(
            AccountService accountService,
            AccountAuthorizationService authorization,
            LedgerBalanceClient ledgerBalanceClient) {
        this.accountService = accountService;
        this.authorization = authorization;
        this.ledgerBalanceClient = ledgerBalanceClient;
    }

    public AccountBalanceResponse getBalance(UUID accountId, Jwt jwt, String correlationId) {
        var account = accountService.get(accountId);
        authorization.requireRead(jwt, account);

        LedgerBalance balance = ledgerBalanceClient.getBalance(accountId, correlationId);
        if (balance == null
                || !accountId.equals(balance.accountId())
                || !account.currency().equals(balance.currency())
                || balance.balance() == null
                || balance.balance().scale() > 2
                || balance.asOf() == null) {
            throw new LedgerBalanceClient.LedgerBalanceUnavailableException(null);
        }
        return new AccountBalanceResponse(
                accountId, balance.currency(), balance.balance().toPlainString(), balance.asOf());
    }
}
