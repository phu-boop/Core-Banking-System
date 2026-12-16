# Core Business Workflows

Hệ thống Core Banking cho phép khách hàng thực hiện giao dịch chuyển tiền và theo dõi kết quả. Tài liệu này tập trung vào luồng vừa triển khai: chỉ gửi thông báo inbox khi Transfer xác nhận giao dịch thất bại vì không đủ số dư.

## Domain Entities

| Entity | Service / Bounded Context | Ý nghĩa nghiệp vụ | Quan hệ chính |
|---|---|---|---|
| Retail Transfer | Transfer / Chuyển tiền | Giao dịch chuyển tiền nội bộ do khách hàng khởi tạo; Transfer là nguồn sự thật về trạng thái giao dịch. | Gắn với tài khoản nguồn, tài khoản đích, người khởi tạo và có thể tham chiếu Ledger journal. |
| Ledger Journal | Ledger / Sổ cái | Bút toán tài chính ghi nhận việc hạch toán giao dịch. | Transfer chỉ chuyển sang `SETTLED` khi Ledger xác nhận bút toán đã được ghi nhận. |
| TransferFailed event | Transfer → Notification / Tích hợp sự kiện | Thông tin sự kiện bất biến báo một giao dịch đã thất bại vì `INSUFFICIENT_FUNDS`. | Thuộc một transfer; chứa người nhận, mã lỗi, thời điểm và correlation ID. |
| Notification Inbox Item | Notification / Thông báo | Bản ghi thông báo trong ứng dụng, có trạng thái đã đọc/chưa đọc. | Thuộc người dùng Identity và tham chiếu transfer bị lỗi; không làm thay đổi trạng thái tài chính. |
| Identity User | Identity / Danh tính | Người dùng đã xác thực và là người khởi tạo giao dịch. | Được dùng làm người nhận thông báo; Notification tra cứu danh tính qua Identity thay vì tin user ID do trình duyệt gửi. |

## Service-to-Domain Mapping

| Service | Domain Context | Dữ liệu sở hữu hoặc vai trò | Phụ thuộc bên ngoài |
|---|---|---|---|
| Frontend Next.js | Kênh khách hàng | Gửi lệnh chuyển tiền qua API proxy, hiển thị inbox và thao tác đánh dấu đã đọc. | Transfer Service, Notification Service, phiên đăng nhập Auth.js. |
| Transfer Service | Chuyển tiền | Quản lý transfer, idempotency, trạng thái, audit và transactional outbox. | Identity xác định user/party; Account kiểm tra tài khoản; Ledger quyết định hạch toán; Kafka chuyển sự kiện. |
| Ledger Service | Sổ cái | Nguồn xác nhận giao dịch đã được ghi sổ hoặc bị từ chối. | Được Transfer gọi qua API. |
| Identity Service | Danh tính | Nguồn xác thực user ID và party của khách hàng. | Được Transfer và Notification gọi để xác minh danh tính. |
| Notification Service | Thông báo | Tiêu thụ sự kiện, chống trùng và lưu inbox; cung cấp API đọc/đánh dấu đã đọc. | Kafka và Identity. |
| Kafka | Vận chuyển sự kiện | Chuyển `TransferFailed` theo cơ chế bất đồng bộ; không sở hữu trạng thái giao dịch hoặc inbox. | Transfer publisher và Notification consumer. |

## Primary Workflows

### Workflow 1: Chuyển tiền và phát thông báo cho lỗi đã xác nhận

1. Người dùng gửi yêu cầu chuyển tiền nội bộ từ giao diện. Frontend proxy chuyển tiếp yêu cầu tới Transfer và giữ idempotency key để tránh tạo giao dịch trùng khi gửi lại cùng một lệnh.
2. Transfer kiểm tra dữ liệu yêu cầu, tra cứu principal qua Identity, xác nhận quyền sở hữu và trạng thái tài khoản qua Account, rồi lưu transfer cùng thông tin idempotency/audit.
3. Transfer gọi Ledger để hạch toán:
   - Ledger xác nhận thành công: transfer thành `SETTLED` và lưu journal ID.
   - Ledger trả HTTP 422 xác nhận `INSUFFICIENT_FUNDS`: transfer thành `FAILED`; Transfer lưu mã lỗi, audit và sự kiện outbox trong cùng giao dịch cơ sở dữ liệu.
   - Timeout, lỗi 5xx hoặc lỗi kết nối: kết quả chưa rõ nên transfer giữ `PROCESSING`; không phát thông báo thất bại.
   - Lỗi 4xx khác có thể làm transfer thất bại nhưng không tạo thông báo inbox theo phạm vi hiện tại.
4. Publisher chạy định kỳ, nhận một sự kiện outbox đang chờ bằng lease, gửi lên Kafka với transfer ID làm message key. Khi Kafka xác nhận đã nhận, outbox chuyển thành `PUBLISHED`.
5. Nếu gửi Kafka lỗi hoặc timeout, publisher trả sự kiện về `PENDING`, tăng số lần thử và lên lịch retry với backoff tối đa 60 giây. Lease hết hạn cho phép worker khác nhận lại sự kiện nếu tiến trình chết giữa chừng.
6. Notification nhận sự kiện, kiểm tra schema và chỉ chấp nhận đúng event `TransferFailed` phiên bản 1 với failure code `INSUFFICIENT_FUNDS`. Notification ghi nhận event đã xử lý và tạo inbox item trong cùng transaction.
7. Inbox item được tạo ở trạng thái đã lưu trong Notification Service; nó không làm thay đổi `FAILED` trong Transfer và không phải là xác nhận thêm từ Ledger.

### Workflow 2: Xem inbox và đánh dấu thông báo đã đọc

1. Người dùng mở trang Thông báo; giao diện tải tối đa 50 mục mặc định và có thể yêu cầu tối đa 100.
2. Next.js xác minh request cùng origin, lấy access token phía server và gọi Notification Service. Trình duyệt không tự gửi access token tới Notification Service.
3. Notification xác minh JWT, issuer và audience; sau đó gọi Identity với token đó để xác định user ID đang đăng nhập.
4. Notification chỉ trả các inbox item thuộc user ID vừa xác minh. Khi đánh dấu đã đọc, truy vấn cập nhật cũng lọc theo notification ID và user ID đó; item của người khác trả về không tìm thấy.
5. Giao diện cập nhật nhãn đã đọc sau khi API xác nhận. Inbox được tải lại khi mở trang hoặc khi người dùng bấm Tải lại; không có polling nền.

## Cross-Service Data Flows

- **Identity → Transfer:** Transfer lấy user ID và party ID từ Identity; dùng party ID để kiểm tra hai tài khoản thuộc cùng khách hàng, và lưu user ID để làm người nhận sự kiện nếu giao dịch thất bại đủ điều kiện.
- **Account → Transfer:** Account cung cấp thông tin tài khoản để kiểm tra quyền sở hữu, trạng thái hoạt động và tiền tệ trước khi hạch toán.
- **Transfer → Ledger:** Transfer gửi lệnh hạch toán dùng transaction ID và idempotency key. Ledger là bên quyết định giao dịch có được ghi sổ hay bị từ chối.
- **Transfer → Kafka → Notification:** Transfer không gọi trực tiếp Notification. Transactional outbox giúp trạng thái thất bại và ý định phát event được lưu cùng nhau; publisher gửi event bất đồng bộ. Nếu Kafka nhận event nhưng publisher chưa kịp ghi `PUBLISHED`, event có thể được gửi lại.
- **Notification → Identity → Frontend:** Notification xác định user từ JWT qua Identity, lọc dữ liệu inbox theo user ID rồi Next.js chuyển phản hồi về giao diện.
- **Dự phòng lỗi:** Lỗi Ledger chưa xác định giữ transfer ở `PROCESSING`, sau đó luồng reconcile có thể kiểm tra kết quả Ledger hoặc thử lại cùng operation key. Kafka send lỗi được retry từ outbox; consumer lỗi được retry theo cấu hình, rồi chuyển sang topic DLT. Không có fallback nào tự kết luận transfer thất bại chỉ vì timeout.

## Business Workflow Sequence

<!-- mermaid-checked: every participant uses `participant Id as "Label"`, no \n in aliases/messages/notes, every alt/opt/loop closed by end, no `:` inside any alias -->
```mermaid
sequenceDiagram
    participant User as "Khách hàng"
    participant Web as "Frontend"
    participant Transfer as "Transfer Service"
    participant Identity as "Identity Service"
    participant Account as "Account Service"
    participant Ledger as "Ledger Service"
    participant TransferDB as "Transfer Database"
    participant Kafka as "Kafka"
    participant Notification as "Notification Service"
    participant NotificationDB as "Notification Database"

    User->>Web: Gửi yêu cầu chuyển tiền nội bộ
    Web->>Transfer: Chuyển tiếp yêu cầu và idempotency key
    Transfer->>Identity: Xác minh user và party
    Identity-->>Transfer: Trả user ID và party ID
    Transfer->>Account: Kiểm tra tài khoản nguồn và đích
    Account-->>Transfer: Trả quyền sở hữu, trạng thái và tiền tệ
    Transfer->>TransferDB: Lưu transfer, idempotency và audit
    Transfer->>Ledger: Yêu cầu ghi sổ
    alt Ledger xác nhận ghi sổ
        Ledger-->>Transfer: Trả journal ID
        Transfer->>TransferDB: Chuyển trạng thái sang SETTLED
    else Ledger xác nhận không đủ số dư
        Ledger-->>Transfer: Trả HTTP 422
        Transfer->>TransferDB: Ghi FAILED, audit và outbox cùng transaction
    else Kết quả Ledger chưa xác định
        Ledger-->>Transfer: Timeout hoặc lỗi 5xx
        Transfer->>TransferDB: Giữ PROCESSING, không tạo failure event
    end
    Transfer-->>Web: Trả kết quả chuyển tiền
    opt Có lỗi không đủ số dư và xác định được người nhận
        loop Publisher quét outbox định kỳ
            Transfer->>TransferDB: Claim event bằng lease
            TransferDB-->>Transfer: Trả event đang chờ
            Transfer-)Kafka: Gửi TransferFailed theo transfer ID
            Kafka-->>Transfer: Xác nhận đã nhận event
            Transfer->>TransferDB: Đánh dấu PUBLISHED
        end
        Kafka-)Notification: Chuyển event TransferFailed
        Notification->>Notification: Kiểm tra schema và mã lỗi
        Notification->>NotificationDB: Ghi processed event và inbox item
        User->>Web: Mở trang thông báo
        Web->>Notification: Tải inbox bằng access token phía server
        Notification->>Identity: Xác minh user từ JWT
        Identity-->>Notification: Trả user ID đang đăng nhập
        Notification->>NotificationDB: Đọc inbox theo user ID
        NotificationDB-->>Notification: Trả các mục thuộc user đó
        Notification-->>Web: Trả danh sách inbox
        Web-->>User: Hiển thị giao dịch thất bại
    end
```

## Business Rules & Decision Logic

- **Chỉ gửi thông báo khi thất bại đã được xác nhận:** HTTP 422 từ Ledger được phân loại `INSUFFICIENT_FUNDS`; timeout, lỗi kết nối và 5xx không phải bằng chứng giao dịch thất bại.
- **Đường reconcile tuân thủ cùng quy tắc:** Nếu chưa thấy operation key ở Ledger, Transfer thử lại cùng key; chỉ kết quả 422 mới tạo failure event. Nếu Ledger đã ghi sổ, transfer được settle.
- **Phạm vi event hiện tại có chủ ý hẹp:** Notification chỉ chấp nhận `TransferFailed`, schema version 1 và failure code `INSUFFICIENT_FUNDS`. Các lỗi 4xx khác không tạo inbox item.
- **Cần có Identity user ID:** Nếu không tìm được user khởi tạo, Transfer ghi cảnh báo và không xếp event thông báo vào outbox.
- **Idempotency của lệnh và sự kiện:** Transfer kiểm tra idempotency key cùng payload hash. Outbox giới hạn event theo transfer và event type. Notification chống phát lại bằng `(event_id, consumer_name)` và notification key `transfer-failed:<transferId>`.
- **At-least-once, không tuyên bố exactly-once:** Có thể có gửi lặp khi publisher chết sau khi Kafka nhận nhưng trước khi DB đánh dấu `PUBLISHED`; Notification deduplicate để chỉ tạo một inbox item.
- **Ranh giới trạng thái:** Transfer sở hữu trạng thái tài chính (`ACCEPTED`, `PROCESSING`, `SETTLED`, `FAILED`). Inbox có trạng thái đọc riêng qua `read_at`; đọc thông báo không sửa transfer.
- **Tính nguyên tử:** Transfer ghi trạng thái thất bại và outbox trong cùng transaction cơ sở dữ liệu. Notification ghi processed-event và inbox item trong cùng transaction, tránh đánh dấu event đã xử lý mà thiếu inbox item.
- **Retry và lỗi:** Publisher retry có backoff tối đa 60 giây và lease 2 phút; consumer có một lần nhận ban đầu cùng tối đa 9 lần retry theo cấu hình mặc định, sau đó gửi đến DLT.
- **Ủy quyền inbox:** JWT phải hợp lệ và có audience `notification-service`; Notification lấy user ID qua Identity và luôn giới hạn list/read theo user đó. Request proxy của frontend phải cùng origin.
- **Giới hạn giao diện:** Inbox chỉ tải khi mở trang hoặc bấm Tải lại; mặc định 50 bản ghi, tối đa 100. Không có push notification hay polling nền trong triển khai hiện tại.

## Source Anchors

- Transfer classification, transaction, reconciliation and conditional event creation: [RetailTransferService.java](../../../../../services/transfer-service/src/main/java/com/banking/platform/transfer/application/RetailTransferService.java).
- JSON event creation and transfer status persistence: [JdbcRetailTransferRepository.java](../../../../../services/transfer-service/src/main/java/com/banking/platform/transfer/persistence/JdbcRetailTransferRepository.java).
- Outbox claiming, Kafka publishing and retry: [TransferFailedEventPublisher.java](../../../../../services/transfer-service/src/main/java/com/banking/platform/transfer/application/TransferFailedEventPublisher.java), [TransferEventOutboxRepository.java](../../../../../services/transfer-service/src/main/java/com/banking/platform/transfer/application/port/out/TransferEventOutboxRepository.java), and [JdbcTransferEventOutboxRepository.java](../../../../../services/transfer-service/src/main/java/com/banking/platform/transfer/persistence/JdbcTransferEventOutboxRepository.java).
- Event validation, deduplication and inbox persistence: [TransferFailedEventListener.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/integration/TransferFailedEventListener.java), [NotificationService.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/application/NotificationService.java), and [JdbcNotificationRepository.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/persistence/JdbcNotificationRepository.java).
- JWT validation, Identity lookup and recipient-scoped endpoints: [NotificationSecurityConfiguration.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/config/NotificationSecurityConfiguration.java), [IdentityPrincipalClient.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/integration/IdentityPrincipalClient.java), and [NotificationInboxController.java](../../../../../services/notification-service/src/main/java/com/banking/platform/notification/web/NotificationInboxController.java).
- Frontend proxy and inbox rendering: [route.ts](../../../../../frontend/src/app/api/notifications/route.ts), [read route.ts](../../../../../frontend/src/app/api/notifications/%5BnotificationId%5D/read/route.ts), and [notification-inbox.tsx](../../../../../frontend/src/app/notifications/notification-inbox.tsx).
