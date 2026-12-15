const statusPresentation = {
  ACCEPTED: {
    title: "Yêu cầu đã được tiếp nhận",
    detail: "Transfer Service đã tiếp nhận yêu cầu. Trạng thái cuối cùng chưa được xác nhận.",
    className: "transfer-status-info",
    reconcile: true,
    terminal: false,
  },
  PROCESSING: {
    title: "Đang xác minh kết quả",
    detail:
      "Chưa thể xác nhận giao dịch đã hoàn tất hay chưa. Đừng gửi lại thành một giao dịch mới.",
    className: "transfer-status-pending",
    reconcile: true,
    terminal: false,
  },
  SETTLED: {
    title: "Chuyển tiền hoàn tất",
    detail: "Ledger đã xác nhận journal được ghi nhận.",
    className: "transfer-status-settled",
    reconcile: false,
    terminal: true,
  },
  FAILED: {
    title: "Chuyển tiền không hoàn tất",
    detail: "Transfer Service xác nhận yêu cầu không được hoàn tất. Không có biên nhận thành công.",
    className: "transfer-status-failed",
    reconcile: false,
    terminal: true,
  },
};

const errorPresentation = {
  unauthorized: {
    title: "Phiên đăng nhập không còn hợp lệ",
    detail: "Đăng nhập lại trước khi gửi hoặc kiểm tra trạng thái chuyển tiền.",
    retry: false,
  },
  forbidden: {
    title: "Bạn chưa được cấp quyền chuyển tiền",
    detail: "Identity hoặc phạm vi tài khoản/chi nhánh chưa cho phép thao tác này.",
    retry: false,
  },
  "not-found": {
    title: "Không tìm thấy giao dịch",
    detail: "Transfer Service không tìm thấy mã giao dịch được yêu cầu.",
    retry: false,
  },
  conflict: {
    title: "Yêu cầu bị xung đột",
    detail: "Yêu cầu không khớp với trạng thái hoặc khóa idempotency hiện có.",
    retry: false,
  },
  "insufficient-funds": {
    title: "Số dư không đủ",
    detail: "Ledger từ chối ghi nợ vì tài khoản nguồn không đủ số dư.",
    retry: false,
  },
  "validation-failed": {
    title: "Thông tin chuyển tiền không hợp lệ",
    detail: "Kiểm tra lại tài khoản, số tiền VND và cấu hình xử lý.",
    retry: false,
  },
  "configuration-missing": {
    title: "Transfer API chưa được cấu hình",
    detail: "Cần cấu hình Transfer API và processing branch phía server.",
    retry: false,
  },
  unavailable: {
    title: "Chưa nhận được kết quả từ Transfer Service",
    detail:
      "Nếu vừa gửi lệnh, hãy gửi lại đúng yêu cầu để dùng lại cùng khóa idempotency; không tạo giao dịch mới.",
    retry: true,
  },
  "invalid-response": {
    title: "Phản hồi Transfer Service không hợp lệ",
    detail: "Không thể xác nhận trạng thái giao dịch. Hãy kiểm tra lại trước khi gửi lệnh khác.",
    retry: true,
  },
};

export function getTransferStatusPresentation(status) {
  const presentation = statusPresentation[status];
  if (!presentation) {
    throw new TypeError(`Unsupported retail transfer status: ${status}`);
  }
  return presentation;
}

export function getTransferErrorPresentation(status) {
  const presentation = errorPresentation[status];
  if (!presentation) {
    throw new TypeError(`Unsupported transfer error state: ${status}`);
  }
  return presentation;
}

export function transferPayloadKey(payload, previous, createKey = () => crypto.randomUUID()) {
  const fingerprint = JSON.stringify({
    sourceAccountId: payload.sourceAccountId,
    destinationAccountId: payload.destinationAccountId,
    amount: payload.amount,
  });
  if (previous?.fingerprint === fingerprint) {
    return previous;
  }
  return { fingerprint, key: createKey() };
}
