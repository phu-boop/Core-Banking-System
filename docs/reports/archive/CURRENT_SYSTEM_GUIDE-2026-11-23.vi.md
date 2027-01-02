# Hướng dẫn hệ thống hiện tại

Tài liệu này giải thích hệ thống đang có trong source code, tập trung vào cách các thành phần liên hệ với nhau và những gì đã/chưa được triển khai. Đây là hướng dẫn để đọc hệ thống, không phải xác nhận hệ thống đã sẵn sàng cho production.

## 1. Tóm tắt nhanh

Core Banking System hiện là một **monorepo Maven gồm nhiều Spring Boot service**, một ứng dụng Next.js và công cụ CLI. Mỗi service sở hữu nghiệp vụ và schema dữ liệu riêng; các service gọi nhau chủ yếu qua REST. Keycloak xác thực người dùng, còn Identity Service ánh xạ danh tính Keycloak sang người dùng nội bộ và cung cấp quyền trong những luồng đã chuyển sang dùng Identity.

Một số luồng nghiệp vụ đã chạy được ở mức lát cắt đầu tiên, ví dụ:

- Tạo Party/customer và Account.
- Đọc account của chính khách hàng qua quyền `account:read` do Identity trả về.
- Xem danh sách account của chính khách hàng trên giao diện web; số account được che, không hiển thị số dư hoặc giao dịch.
- Chuyển tiền nội bộ retail theo luồng Transfer → Ledger.
- Thiết lập approval policy, gửi yêu cầu duyệt và kiểm tra trạng thái duyệt.
- Retail Seed cố định `DEMO-CUST-001` cho môi trường local.

Điều này **không** có nghĩa hệ thống đã hỗ trợ đầy đủ vận hành ngân hàng thật: chưa có nhà cung cấp thanh toán liên ngân hàng production hoặc settlement/reconciliation hoàn chỉnh; giao diện web có danh sách account chỉ đọc và form khởi tạo retail internal transfer, nhưng chưa có transaction history, customer onboarding, corporate/interbank transfer hay approval UI. Luồng transfer UI cần đúng audience, grant account/branch và processing branch được cấu hình phía server; không đồng nghĩa đã sẵn sàng production.

## 2. Bản đồ thành phần

```mermaid
flowchart LR
    Browser["Trình duyệt / Next.js"] --> KC["Keycloak"]
    CLI["Identity Provisioner CLI"] --> KC
    Browser --> Identity["Identity Service"]
    CLI --> Provisioner["Identity Provisioner"]
    Provisioner --> Party["Party Service"]
    Provisioner --> Account["Account Service"]
    Provisioner --> Identity
    Provisioner --> KC
    Account --> Identity
    Account --> Party
    Transfer["Transfer Service"] --> Corporate["Corporate Service"]
    Transfer --> Ledger["Ledger Service (luồng retail nội bộ)"]
    Transfer --> Payment["Payment Service (liên ngân hàng)"]
    Corporate --> Party
    Corporate --> Identity
```

Sơ đồ thể hiện các kết nối quan trọng trong code hiện tại, không phải sơ đồ triển khai đầy đủ. Chưa có API Gateway được chọn/triển khai làm cổng chung cho mọi API.

## 3. Service nào chịu trách nhiệm gì?

| Thành phần | Trách nhiệm hiện có | Giới hạn cần nhớ |
|---|---|---|
| **Keycloak** | Đăng nhập OIDC, phát access token, quản lý trạng thái đăng nhập và yêu cầu đổi mật khẩu. | Không phải nguồn dữ liệu nghiệp vụ Party/Account; role trong Keycloak không tự tạo Identity mapping hoặc business grant. |
| **Identity Service** | Xác thực token, ánh xạ `(issuer, subject)` sang `userId` nội bộ, trả principal và scoped grants; có API directory chỉ đọc theo Party allowlist. | API runtime chỉ đọc. Không có API công khai để tạo mapping, role assignment hay grant. |
| **Identity Provisioner** | Workload riêng cho lệnh gán/thu hồi role có kiểm soát và Retail Seed local. | Không phải Identity Service, không có UI; role assignment chỉ hỗ trợ `SELF`. Retail Seed chỉ nhận fixture cố định và chỉ dành cho local. |
| **Party Service** | Master data Party/customer; tạo, đọc, cập nhật hồ sơ cá nhân và cung cấp Party reference nội bộ. | Tự động ghép khách hàng trùng chưa được triển khai; định danh nhạy cảm được lưu dưới dạng hash trong profile, không phải raw National ID. |
| **Account Service** | Tạo/đọc account, block/unblock, endpoint nội bộ phục vụ Retail Seed và `GET /v1/accounts` cho danh sách account của khách hàng. | Identity là nguồn quyền cho lát cắt đọc account của chính khách hàng; các luồng quản trị khác chưa đồng loạt chuyển sang Identity authorization. |
| **Branch Service** | Tạo và đọc danh mục chi nhánh; giới hạn danh sách theo branch grant. | Không quản lý Teller credential, customer-branch assignment hay processing branch cho giao dịch. |
| **Corporate Service** | Organization, Membership/Mandate và approval policy/request/decision có thứ tự. | Không tự thực hiện giao dịch tài chính. Một số quyết định/claim authorization và owner API vẫn là lát cắt đầu tiên. |
| **Transfer Service** | Nhận transfer, giữ trạng thái, gọi Corporate để tạo/đọc approval; có luồng retail nội bộ gọi Ledger. | Corporate transfer được duyệt chưa đồng nghĩa đã được thực thi: execution adapter hiện là placeholder/deferred. Hủy transfer chưa hỗ trợ. |
| **Ledger Service** | Ghi journal VND cân bằng, đọc journal/balance và tạo journal đảo. | API là internal; cần caller đáng tin cậy. Không tự chọn quy tắc settlement hoặc nhà cung cấp liên ngân hàng. |
| **Payment Service** | Lưu yêu cầu thanh toán external, idempotency, audit và dispatch intent; xử lý trạng thái chưa xác định và reconciliation. | Chưa có provider production, settlement finality hay chính sách replay/reversal production. |
| **Audit Service** | Ghi và tìm kiếm audit record qua API nội bộ/API đọc. | Không nên hiểu là mọi thao tác của mọi service đã tự động tập trung vào đây; nhiều service còn sở hữu audit record riêng. |
| **Notification Service** | Lưu notification và delivery attempt, có dispatcher/outbox. | Adapter hiện là mock; chưa có nhà cung cấp notification production. |
| **Reporting Service** | Truy vấn report theo loại, thời gian và scope; tạo export job. | Không phải nguồn ghi dữ liệu giao dịch; phạm vi projection/acceptance còn hạn chế. |
| **API Docs Service** | Proxy OpenAPI spec của service đã cấu hình để tập trung tài liệu API. | Không phải API Gateway và không xử lý nghiệp vụ. |
| **Frontend** | Next.js/Auth.js, đăng nhập Keycloak, gọi Identity/Account phía server; có directory người dùng được cấp quyền và trang danh sách account retail chỉ đọc. | Transaction, customer onboarding và approval chưa được tích hợp vào UI; trang account không hiển thị số dư hoặc lịch sử giao dịch. |
| **Service Template** | Mẫu/scaffolding cho service Spring Boot mới. | Không phải service nghiệp vụ đang phục vụ traffic. |

README của các lát cắt chính: [Identity Service](../../../services/identity-service/README.md), [Identity Provisioner](../../../services/identity-provisioner/README.md), [Party](../../../services/party-service/README.md), [Branch](../../../services/branch-service/README.md), [Corporate](../../../services/corporate-service/README.md), [Transfer](../../../services/transfer-service/README.md), [Payment](../../../services/payment-service/README.md), [Frontend](../../../frontend/README.md).

## 4. Đăng nhập, danh tính và quyền: ba khái niệm khác nhau

Một người dùng trong luồng này liên quan đến ba lớp:

1. **Keycloak user**: tài khoản đăng nhập, có `sub` (subject) trong token.
2. **Identity mapping**: bản ghi nội bộ liên kết chính xác `(issuer, subject)` với `userId`, có thể có `partyId`, và phải ở trạng thái `ACTIVE`.
3. **Business role/grant**: quyền nghiệp vụ được cấp cho `userId`, kèm scope như `SELF`, `ORGANIZATION` hoặc `BRANCH`.

Vì vậy:

- Đăng nhập Keycloak thành công **không đảm bảo** người dùng được phép vào nghiệp vụ. Thiếu mapping ACTIVE sẽ bị từ chối.
- Client role `operator`/`approver` trong Keycloak dùng để vào Identity Provisioner; đây không phải business role như `RETAIL_CUSTOMER`.
- Role catalog ở trạng thái `ACTIVE` chưa chắc đã có thể gán. Provisioner chỉ chấp nhận role/version đã publish và mọi permission gắn vào phải ACTIVE.
- Theo cấu hình hiện tại, `RETAIL_CUSTOMER` v1 đã publish và `account:read` là permission ACTIVE duy nhất. Provisioner chỉ gán `SELF`; `scopeId` phải là Party ID của người dùng.
- Identity là nguồn quyền chính thức cho lát cắt đọc account của chính khách hàng. Các authorization path khác còn có quy ước JWT claim riêng theo service và chưa đồng loạt được chuyển đổi. Xem [ADR-013](../../decisions/ADR-013-identity-authoritative-user-authorization.md) và [README Identity](../../../services/identity-service/README.md).

## 5. Dữ liệu nằm ở đâu?

Các service dùng schema riêng trong PostgreSQL; tên schema tương ứng với owner, ví dụ `identity_schema`, `party_schema`, `account_schema`, `corporate_schema`, `transfer_schema`, `ledger_schema` và `payment_schema`. Mỗi service có migration Flyway riêng và database runtime role riêng. Migration được chạy tách biệt; ứng dụng không tự chạy migration khi khởi động.

| Schema/owner | Dữ liệu tiêu biểu |
|---|---|
| Identity | Identity mapping, grant/role catalog, role version/assignment, provisioning request/approval/audit, Retail Seed run và Party allowlist cho directory. |
| Party | Party, Individual Profile, audit và idempotency của thao tác Party. |
| Account | Account, trạng thái, audit và idempotency của thao tác tạo account. |
| Branch | Branch và audit của branch. |
| Corporate | Organization, approval policy/version/level, approval request/step/history, Membership, Mandate và decision idempotency. |
| Transfer | Transfer doanh nghiệp, trạng thái approval/payment tham chiếu; cùng bảng riêng cho retail transfer và idempotency. |
| Ledger | Journal, journal entries, reversal và dữ liệu phục vụ đọc balance. |
| Payment | Payment submission, outcome/history và dispatch outbox. |
| Audit / Notification / Reporting | Audit records; notification và delivery attempts/outbox; report projection/export jobs tương ứng. |

ID tham chiếu giữa hai service thường là logical reference được kiểm tra qua API owner, không phải foreign key xuyên schema. Ví dụ Corporate gọi Party API để kiểm tra Party; Corporate không sở hữu bản sao đầy đủ hồ sơ Party.

## 6. Các luồng nghiệp vụ chính hiện có

### 6.1 Retail Seed local — ví dụ cụ thể về nhiều service phối hợp

Retail Seed **không phải công cụ import khách hàng thật hoặc seed hàng loạt**. Nó chỉ tạo/resume fixture `DEMO-CUST-001`; cấu hình phải khóa vào local và các URL loopback.

Quy trình:

1. Operator dùng CLI đăng nhập bằng OAuth Device Authorization Grant và chạy `retail-seed prepare`.
2. Provisioner lưu run/idempotency state, rồi yêu cầu Party Service tạo hoặc tìm lại Party `INDIVIDUAL` ACTIVE.
3. Provisioner tạo hoặc xác minh Keycloak user cố định ở trạng thái disabled; tạo Identity mapping trỏ đến Party.
4. Provisioner yêu cầu Account Service tạo/xác minh account cố định `DEMO-ACC-CUST-001`, loại `PAYMENT`, tiền tệ `VND`.
5. Provisioner tạo request gán `RETAIL_CUSTOMER` v1 với scope `SELF`, nhưng role assignment chưa có hiệu lực cho tới khi qua phê duyệt.
6. Một **approver khác** phê duyệt đúng `payloadHash`; operator áp dụng request.
7. Operator chạy `retail-seed complete`. Provisioner kiểm tra lại Party, Account, Identity mapping, assignment và trạng thái Keycloak; sau đó bật user nhưng giữ yêu cầu `UPDATE_PASSWORD`.

| Nơi ghi | Nội dung tạo/cập nhật |
|---|---|
| `party_schema` | Party fixture và các record audit/idempotency do Party Service quản lý. |
| `account_schema` | Account fixture và các record audit/idempotency của Account Service. |
| `identity_schema` | Retail seed run/stage, Identity mapping, Role Assignment, request/approval/application và audit Provisioner. |
| Keycloak | User fixture bị disable trong lúc chuẩn bị; chỉ enable sau `complete`, bắt buộc đổi mật khẩu lần đầu. |

Các service owner vẫn thực hiện ghi dữ liệu của chính mình; Provisioner điều phối qua API, không ghi trực tiếp vào schema Party/Account. Tài liệu từng được tham chiếu là `command.md`, nhưng file này không có trong repository; chưa xác minh được runbook thay thế tương đương. Thử lại run chưa hoàn tất bằng **cùng idempotency key và cùng nội dung**; không tạo run mới để né lỗi.

### 6.2 Đọc account của khách hàng

Trang `/accounts` gọi `GET /api/accounts` cùng origin nên request này xuất hiện trong DevTools Network. Next.js route đọc session cookie và access token phía server rồi proxy tới `GET /v1/accounts`; browser không nhận token và không gọi Account Service trực tiếp. Account Service lấy access token để hỏi Identity principal, yêu cầu grant `account:read` với `SELF` scope đúng Party ID, sau đó tự truy vấn các account có `party_id` bằng Party đáng tin cậy đó. API không dùng Party ID do client gửi; nếu request kèm Party ID khác thì giá trị đó không thể đổi phạm vi dữ liệu. API trả `200` với `accounts: []` khi truy vấn thành công nhưng không có account. Identity từ chối hoặc không sẵn sàng thì không trả danh sách như một kết quả rỗng.

Response chỉ có account ID, account number đã che (chỉ giữ bốn ký tự cuối), loại account, tiền tệ và trạng thái. Account ở trạng thái BLOCKED hoặc CLOSED vẫn xuất hiện với trạng thái thật. Giao diện không trả token xuống browser và không hiển thị số dư, giao dịch hoặc thao tác thay đổi account. Cấu hình frontend server-to-server là `ACCOUNT_API_BASE_URL`; xem [README frontend](../../../frontend/README.md).

Client gọi `GET /v1/accounts/{accountId}` bằng access token. Account Service kiểm tra token, gọi Identity để lấy principal/grant, rồi chỉ cho phép đọc nếu có `account:read` với `SELF` scope đúng Party ID và Party đó đúng là chủ account. Identity unavailable hoặc mapping không hợp lệ sẽ không được biến thành quyền truy cập mặc định.

### 6.3 Chuyển tiền nội bộ retail

`POST /v1/transfers/internal` yêu cầu `Idempotency-Key`; Transfer Service kiểm tra channel/branch/account context, resolve principal Party và xác minh source/destination account qua Account Service trước khi ghi trạng thái hoặc gọi Ledger. Retail internal transfer hiện chỉ cho phép cả hai account thuộc Party đã resolve và cả hai đều `ACTIVE`. Ledger chỉ nhận journal VND có ít nhất hai entry và tổng debit phải bằng tổng credit. Retail journal có thể bật `enforceSufficientFunds=true`; Ledger khóa theo source account, kiểm tra posted balance và từ chối HTTP 422 nếu source debit vượt balance. Khi Ledger trả thành công, transfer thành `SETTLED`; nếu kết nối timeout, Transfer giữ `PROCESSING`; endpoint reconcile mới chỉ chuyển `SETTLED` sau khi truy vấn chính xác operation key và xác nhận Ledger journal `POSTED`.

Đây là luồng riêng với Corporate approval transfer. Không nên suy luận rằng mọi loại transfer hiện đều đi qua cùng state machine.

### 6.4 Corporate approval và transfer

Corporate Service quản lý policy có version; request được gắn với policy version tại thời điểm gửi, rồi xử lý các bước duyệt theo thứ tự. Transfer Service có thể tạo/refresh approval state. Tuy nhiên execution adapter corporate hiện trả về “chưa cấu hình”; trạng thái APPROVED **chưa có nghĩa** tiền đã được ghi Ledger hoặc thanh toán.

### 6.5 Thanh toán liên ngân hàng

Payment Service lưu submission và dispatch intent trước, worker gọi provider ngoài transaction DB. Timeout/crash/kết quả không hợp lệ chuyển sang `UNRESOLVED`; không tự submit lại một lệnh chưa rõ kết quả. Có endpoint reconciliation để truy vấn provider. Provider production, settlement finality, reversal và quy trình vận hành vẫn chưa được quyết định/triển khai đầy đủ.

## 7. API, bảo mật và vận hành

- Mỗi service business validate bearer token theo cấu hình issuer, audience, signature và thời hạn token.
- API dưới `/internal/...` dành cho kết nối service nội bộ; không nên xem tiền tố URL là thay thế cho xác thực/phân quyền mạng và token.
- `X-Correlation-Id` được dùng để nối log/audit giữa các bước; idempotency key bảo vệ một số lệnh khỏi tạo trùng khi retry.
- Các database runtime role bị giới hạn vào schema/tables thuộc owner; không dùng runtime role để chạy migration.
- API Gateway, event broker và nhà cung cấp production cho một số tích hợp chưa được quyết định. REST là lựa chọn cho các giao tiếp đồng bộ trong lát cắt hiện tại; điều đó không có nghĩa event-driven broker đã được chọn.
- Frontend vẫn là workspace từng phần: có trang account retail chỉ đọc và form retail internal transfer dùng API proxy cùng origin; chưa phải giao diện ngân hàng đầy đủ. Xem [README frontend](../../../frontend/README.md).

## 8. Đã có và chưa nên hiểu là hoàn tất

**Có trong code hiện tại:** các service Spring Boot và schema riêng; Party/Account/Identity slices; catalog role/permission; Provisioner workflow; branch/org/approval slices; Ledger journal/balance/reversal; retail internal transfer; Payment boundary với trạng thái unresolved; Audit, Notification, Reporting và API docs service.

**Chưa hoàn tất hoặc còn mở:** API Gateway; event broker và event delivery tổng quát; authorization chuyển hết sang Identity; onboarding/duplicate resolution hoàn chỉnh; corporate transfer execution adapter; interbank provider/protocol và settlement/reconciliation production; notification provider thật; customer transaction history, onboarding và corporate approval UI; production deployment/secret-store choices. Retail transfer UI chưa thay thế các gate authorization/runtime và chưa phải production-ready.

Một endpoint hoặc module tồn tại không tự chứng minh luồng nghiệp vụ đã đầy đủ end-to-end hoặc production-ready. Cần phân biệt:

- **API/code có mặt**;
- **tích hợp đã kiểm chứng với service phụ thuộc**;
- **quy tắc nghiệp vụ được owner chấp thuận**;
- **đã có rehearsal/production evidence**.

## 9. Đọc tài liệu trạng thái đúng cách

`CURRENT_STATUS.md` có ghi rõ lần audit cuối là **2026-11-23**, và `PROJECT_ROADMAP.md`/một số tài liệu kiến trúc mô tả cả nội dung đề xuất. Những tài liệu đó hữu ích để hiểu lịch sử, nhưng có thể không phản ánh thay đổi source code mới hơn hoặc có status chưa đồng nhất. Khi cần biết hành vi hiện tại:

1. Kiểm tra controller/service implementation đang chạy.
2. Đọc README của service đó và migration tương ứng.
3. Đối chiếu ADR cho các quyết định nghiệp vụ đã được chấp nhận.
4. Xem docs có trạng thái `OPEN`/`PROPOSED` là chưa được quyết định, không phải tính năng đã triển khai.

Tham khảo thêm [Open Decisions](../../decisions/open-decisions.md), [Architecture overview](../../architecture/BANKING_ARCHITECTURE.md), [ADR-007 về corporate approval](../../decisions/ADR-007-configurable-corporate-approval.md) và [ADR-012 về các lát cắt Phase 2](../../decisions/ADR-012-phase-2-identity-party-corporate-branch.md).
