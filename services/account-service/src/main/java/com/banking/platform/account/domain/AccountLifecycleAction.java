package com.banking.platform.account.domain;

public enum AccountLifecycleAction {
    BLOCK(AccountStatus.BLOCKED),
    UNBLOCK(AccountStatus.ACTIVE),
    CLOSE(AccountStatus.CLOSED);

    private final AccountStatus targetStatus;

    AccountLifecycleAction(AccountStatus targetStatus) {
        this.targetStatus = targetStatus;
    }

    public AccountStatus targetStatus() {
        return targetStatus;
    }

    public boolean allowsTransitionFrom(AccountStatus currentStatus) {
        return switch (this) {
            case BLOCK -> currentStatus == AccountStatus.ACTIVE;
            case UNBLOCK -> currentStatus == AccountStatus.BLOCKED;
            case CLOSE -> currentStatus == AccountStatus.ACTIVE || currentStatus == AccountStatus.BLOCKED;
        };
    }
}
