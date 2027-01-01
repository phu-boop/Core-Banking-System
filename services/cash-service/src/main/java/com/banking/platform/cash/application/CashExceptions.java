package com.banking.platform.cash.application;

public final class CashExceptions {
    private CashExceptions() {}

    public static class InvalidCashException extends RuntimeException {
        private final String code;
        public InvalidCashException(String code, String message) {
            super(message);
            this.code = code;
        }
        public String code() { return code; }
    }

    public static class CashConflictException extends RuntimeException {
        private final String code;
        public CashConflictException(String code, String message) {
            super(message);
            this.code = code;
        }
        public String code() { return code; }
    }

    public static class CashNotFoundException extends RuntimeException {
        public CashNotFoundException(String message) { super(message); }
    }

    public static class CashDependencyException extends RuntimeException {
        public CashDependencyException(String message, Throwable cause) { super(message, cause); }
    }
}
