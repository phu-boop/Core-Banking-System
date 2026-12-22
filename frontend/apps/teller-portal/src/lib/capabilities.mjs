export const tellerCapabilities = {
  customers: {
    title: "Tra cứu khách hàng",
    summary: "Chưa có API lookup cho teller với staff và branch scope.",
    reason: "Chưa xác minh customer lookup API cho nhân viên, employee identity, branch assignment, resource scope và audit requirement.",
    requiredBackendWork: "Cấp staff identity và branch-scoped customer search API; định nghĩa PII minimization, audit, rate limit và security regression tests.",
  },
  accounts: {
    title: "Tra cứu tài khoản",
    summary: "Account API chưa có teller scope.",
    reason: "Account list/balance hiện dùng customer self authorization; không chứng minh teller được phép tra cứu tài khoản của khách hàng tại quầy.",
    requiredBackendWork: "Cung cấp teller account lookup contract có employee/branch/customer scope, field minimization, audit và branch authorization tests.",
  },
  "cash/deposit": {
    title: "Nộp tiền mặt",
    summary: "Chưa có cash posting contract và receipt.",
    reason: "Chưa có API cash deposit đã xác minh. Không gửi Ledger posting trực tiếp từ giao diện.",
    requiredBackendWork: "Thiết kế cash transaction command với teller identity, branch/account/status checks, idempotency, transactional posting, audit và receipt contract; kiểm thử chống ghi trùng.",
  },
  "cash/withdrawal": {
    title: "Rút tiền mặt",
    summary: "Chưa có cash withdrawal contract.",
    reason: "Chưa có API cash withdrawal và kiểm tra đủ điều kiện/cash drawer được xác minh.",
    requiredBackendWork: "Xác định withdrawal policy, available-funds semantics, branch/teller authorization, idempotency, posting, maker-checker (nếu cần), audit và receipt trước UI.",
  },
  receipts: {
    title: "Biên nhận",
    summary: "Chưa xác minh receipt API.",
    reason: "Chưa xác minh receipt API/data contract hoặc yêu cầu lưu trữ/định dạng biên nhận.",
    requiredBackendWork: "Định nghĩa receipt generation/retrieval gắn giao dịch đã xác nhận, data retention, correction/reprint audit và privacy.",
  },
  history: {
    title: "Lịch sử giao dịch tại quầy",
    summary: "Chưa có history API authorized cho teller.",
    reason: "Không có transaction history API được xác minh cho teller. Ledger internal endpoints không phải API tra cứu dành cho UI.",
    requiredBackendWork: "Cung cấp query API có branch/teller/account scope, phân trang, thời gian lưu và redaction; không xây history từ endpoint nội bộ Ledger.",
  },
};
