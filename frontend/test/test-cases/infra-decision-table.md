# Frozen Infra Decision Table

Confirmed environment mode: **mock** (per migration plan questionnaire).

| Dependency | Consumer / Entry Point | Mode | Decision | Auth Method | Reason / Limitation |
|---|---|---|---|---|---|
| Identity / Keycloak session | All protected frontend routes | mock | mock | synthetic session + issuer config | No live external environment or credentials provided; existing Keycloak fixture can provide realm shape. |
| Account service | `/api/accounts`, balance, account lookup | mock | mock | server bearer token from test config | Cross-module and external service dependency; no infra resource identifiers provided. |
| Transfer service | `/api/transfers/internal` | mock | mock | server bearer token | Mock ambiguous, failure, and settled outcomes at HTTP boundary. |
| Notification service | `/api/notifications`, read mutation | mock | mock | server bearer token | Mock valid/invalid inbox payloads and authorization responses. |
| Party / directory service | `/api/party/directory` | mock | mock | server bearer token | Cross-module service; mock scope and denial behavior. |
| Corporate service | `/api/corporate/transfers` | mock | mock | session-derived server scope | Contract is blocked; no real organization/mandate API is available in baseline. |
| Customer history / transaction domain | `/api/history/customer` | mock | mock | server bearer token | Contract is blocked; mock only to record preservation behavior. |
| Teller customer, account, cash, receipt and history APIs | `/api/teller/*` | mock | mock | synthetic Teller principal + branch scope | Contracts are blocked and require approved staff/channel policy. |
| Audit service | `/api/audit/search` | mock | mock | Admin-channel bearer scope | Channel policy and redaction contract are unverified. |
| Reporting / operations service | `/api/operations/health` | mock | mock | Admin-channel bearer scope | Aggregation contract is not implemented. |
| Ledger service | Teller and history boundaries | mock | mock | internal service identity | Browser and Teller flows must never call Ledger directly. |
