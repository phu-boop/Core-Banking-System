# Event Contracts

**Source review:** 2027-01-03. Các contract dưới đây là thiết kế ngoại trừ luồng `TransferFailed` → Notification đã được triển khai cho local/dev; live broker and production status are UNVERIFIED. Kafka chỉ được dùng cho luồng này; các event domain khác và production topology vẫn OPEN, xem [Open Decisions](../../decisions/open-decisions.md). Schema evolution cần backward-compatible theo policy được xác nhận sau này.

## Envelope chung

Mọi event đề xuất có envelope:

```json
{
  "eventId": "unique-event-id",
  "eventType": "TransferRequested",
  "aggregateType": "Transfer",
  "aggregateId": "transfer-id",
  "correlationId": "request-or-workflow-id",
  "causationId": "optional-causative-event-or-command-id",
  "occurredAt": "RFC-3339 UTC timestamp",
  "version": 1,
  "producer": "transfer",
  "payload": {}
}
```

| Trường | Ý nghĩa / yêu cầu |
|---|---|
| `eventId` | ID duy nhất cho event instance; consumer dùng để deduplicate. |
| `eventType` | Tên event ổn định, khớp tên trong bảng contract. |
| `aggregateType`, `aggregateId` | Entity và ID do producer sở hữu; không phải DB foreign key. |
| `correlationId` | Theo dõi một request/workflow xuyên service. |
| `causationId` | Tham chiếu command/event trước đó nếu có. |
| `occurredAt` | Thời điểm producer ghi nhận event, RFC-3339 UTC. |
| `version` | Phiên bản payload nguyên dương; chưa quyết định schema registry. |
| `producer` | Tên context phát event. |
| `payload` | Nội dung nghiệp vụ tối thiểu; không đưa secret/token vào event. |

Tên payload field, PII classification, retention và partitioning là **PROPOSED** và cần review trước triển khai.

## Event catalog

Payload fields dưới đây là tối thiểu đề xuất. `amount` dùng decimal string, currency cho MVP là `VND`; không dùng floating-point.

| Event | Producer → Consumers dự kiến | Payload đề xuất |
|---|---|---|
| `PartyCreated` | Party → Corporate, Account, Reporting | `partyId`, `partyType`, `createdAt` |
| `AccountOpened` | Account → Transfer, Ledger, Notification, Reporting | `accountId`, `partyId`, `accountType`, `currency`, `openedAt` |
| `AccountBlocked` | Account → Transfer, Ledger, Notification, Reporting | `accountId`, `reasonCode`, `blockedAt` |
| `TransferRequested` | Transfer → Transaction, Corporate, Account, Payment | `transferId`, `transactionId`, `sourceAccountId`, `destination`, `amount`, `currency`, `channel`, `requestedBy` |
| `TransferApproved` | Corporate → Transfer, Transaction, Audit | `transferId`, `approvalId`, `organizationId`, `approverId`, `decision`, `decidedAt` |
| `TransferCompleted` | Transfer → Transaction, Ledger, Notification, Reporting | `transferId`, `transactionId`, `amount`, `currency`, `completedAt`, `ledgerReference` |
| `TransferFailed` | Transfer → Notification (implemented MVP); Transaction/Reporting remain proposed | `eventId`, `eventType`, `schemaVersion`, `occurredAt`, `transferId`, `transactionId`, `recipientUserId`, `failureCode`, `correlationId` |
| `JournalPosted` | Ledger → Transfer, Transaction, Reporting, Audit | `journalId`, `transactionId`, `entries[]`, `postedAt` |
| `JournalReversed` | Ledger → Transfer, Transaction, Reporting, Audit | `journalId`, `reversalJournalId`, `reasonCode`, `reversedAt` |
| `PaymentSubmitted` | Payment → Transfer, Transaction, Audit | `paymentId`, `transferId`, `providerReference` (nếu được cấp), `submittedAt` |
| `PaymentSettled` | Payment → Transfer, Transaction, Ledger, Reporting | `paymentId`, `transferId`, `amount`, `currency`, `settledAt`, `externalReference` |
| `NotificationRequested` | Domain producer → Notification | `notificationId`, `recipientRef`, `templateCode`, `channel`, `parameters`, `requestedAt` |
| `AuditEventRecorded` | Audit → Reporting / audit sinks | `auditRecordId`, `actorId`, `action`, `resourceType`, `resourceId`, `result`, `recordedAt` |

Producer/consumer mapping và payload ngoài TransferFailed đều là **PROPOSED**. Với TransferFailed, chỉ phát sau Ledger xác nhận từ chối nghiệp vụ do không đủ số dư (HTTP 422); lỗi timeout/5xx vẫn giữ transfer ở `PROCESSING` và không phát event. Recipient MVP là user khởi tạo, dùng `recipientUserId` đã được xác định và lưu lúc submit. Không phát payload account balance làm nguồn chuẩn; Ledger remains authoritative. Dùng ID/reference thay vì duplicate PII.

TransferFailed v1 hiện dùng JSON event body với các trường trong catalog; event key là `transferId`. `failureCode` hiện chỉ cho phép `INSUFFICIENT_FUNDS`. Transfer ghi event vào `transfer_schema.transfer_event_outbox` cùng transaction với trạng thái `FAILED`; Notification ghi `processed_events` và inbox item nguyên tử trong `notification_schema`.

## Delivery, retry and deduplication

- **Transactional Outbox (mandatory design rule):** producer ghi thay đổi nghiệp vụ và outbox record trong cùng local DB transaction. TransferFailed dùng polling publisher, at-least-once; publisher retry đến broker ack, consumer deduplicates. Các publisher khác chưa được triển khai.
- Không có distributed transaction giữa database service và broker được giả định.
- **At-least-once delivery:** thiết kế consumer phải chịu duplicate; đúng semantics cuối cùng phụ thuộc broker và cần xác nhận.
- **Consumer idempotency:** lưu processed `eventId` hoặc business idempotency marker trong cùng transaction với side effect. Unique constraint đề xuất để ngăn áp dụng lại.
- **Ordering:** chỉ giả định thứ tự trong một aggregate nếu broker/config cho phép; consumer nên kiểm tra aggregate/version và xử lý stale/out-of-order event an toàn.
- **Retry:** TransferFailed local consumer cho tối đa 10 total delivery attempts (initial attempt + 9 retries), exponential backoff 1–60 giây; sau đó mọi record lỗi được chuyển sang DLT. Production policy vẫn OPEN.
- **Dead-letter:** TransferFailed local consumer dùng topic `banking.transfer.events.v1.DLT`; replay chưa có tool/endpoint hỗ trợ và cần quy trình kiểm soát, audit. Production policy vẫn OPEN.
- Event chứa outcome chưa xác định không được quy thành `TransferFailed` chỉ vì timeout.
  - Interbank timeout and unavailable provider response remain `UNRESOLVED`, not a failed event.
  - `PaymentSettled` and `TransferFailed` require a verified outcome source; stale/duplicate outcomes are not reapplied.
- PII, retention, encryption, schema registry, partition keys và replay authorization cần thiết kế trước triển khai.
- TransferFailed local consumer defaults: maximum 10 total attempts, exponential backoff from 1 second to 60 seconds; then dead-letter. Transfer outbox publisher retries until broker acknowledgement with backoff capped at 60 seconds. Production retry/DLQ and retention policies remain OPEN.

## Event-specific notes

- `TransferRequested` không đồng nghĩa transfer đã accepted, approved, settled hay posted.
- TransferFailed is keyed by `transferId`; its payload carries the initiating `recipientUserId` and allowlisted `failureCode`, not a token, contact detail, account number, balance, raw exception, or transfer amount.
- `TransferApproved` là quyết định approval; `TransferCompleted` chỉ được phát khi Transfer xác định completion theo business/network contract. Completion criteria cho interbank còn OPEN.
- `PaymentSettled` báo external outcome do Payment xác minh; không tự thay thế posting của Ledger.
- Chỉ Ledger phát `JournalPosted` / `JournalReversed`; event không cấp quyền ghi trực tiếp vào schema Ledger.
- Account does not consume Ledger events to become a balance authority; balance reads belong to Ledger or an explicitly non-authoritative projection.
- `AuditEventRecorded` là xác nhận record đã được Audit lưu; không dùng event này để thay thế audit write đồng bộ cho thao tác bắt buộc audit.

Xem [API Contracts](./API-CONTRACTS.md), [Bounded Contexts](../domain/BOUNDED_CONTEXTS.md), [Business Rules](../domain/BUSINESS-RULES.md) và [Open Decisions](../../decisions/open-decisions.md).
