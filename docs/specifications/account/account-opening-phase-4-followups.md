# Account Opening — Phase 4 & Hardening Checklist

**Created**: 2026-12-31
**Parent Spec**: [feature-spec.md](./account-opening.md)
**Baseline Commit**: `91098b4`
**Status**: Completed

Danh sách 4 nhóm việc tiếp theo để ổn định, tái lập môi trường local và hoàn tất Phase 4 của luồng Mở tài khoản (Maker–Checker).

---

## 1. Tự động refresh Keycloak access token (Auth.js)

**Vấn đề:** Keycloak cấp access token mặc định sống **5 phút**, trong khi session Auth.js sống **1 giờ** (`maxAge: 60 * 60`). Sau 5 phút, user vẫn ở trạng thái đăng nhập nhưngservice`, `identity-service`, `identity-provisioner`, …) và frontend (`@corebank/api-contracts`, `@corebank/auth-utils`, `internet-banking`, `admin-portal`, `teller-portal`).
- [x] Hạ `spring.datasource.hikari.maximum-pool-size: 4` (`minimum-idle: 1`) trong `application-local.yml` cho toàn bộ 13 backend services có datasource (tạo mới cho `identity-provisioner` và `service-template`).
- [x] Cập nhật `docs/specifications/account/account-opening.md`: cập nhật trạng thái Phase 1–4 và thêm **Mục 16 (Runbook ngắn gọn)**.

---

## 4. Dọn code & kiểm chứng

**Phạm vi:**
- [x] Xóa `console.log("session", session);` trong `frontend/apps/teller-portal/src/app/user-provisioning/page.tsx`.
- [x] Xóa dòng `signIn` dư trong `frontend/apps/teller-portal/src/auth.ts` (hết warning ESLint).
- [x] Xóa `console.log("getServerAccessToken", { token });` trong `frontend/apps/internet-banking/src/lib/server-session.ts`.
- [x] Kiểm thử `account-service` `mvn verify`, frontend `test`/`lint`/`typecheck`, và cập nhật `graphify`.
- [x] Commit các thay đổi sau khi bạn xác nhận.
 mọi API backend trả `401`.

**Phạm vi:**
- [x] `frontend/packages/auth-utils/`: thêm helper dùng chung `refreshKeycloakAccessToken` (`keycloak-refresh.mjs`, `keycloak-refresh.d.mts`, export `./keycloak-refresh`).
- [x] `frontend/apps/admin-portal/src/auth.ts`: lưu `refreshToken` + `accessTokenExpiresAt` trong JWT cookie (HttpOnly), tự refresh khi còn dưới ngưỡng 60s; nếu refresh lỗi thì gán `token.error = "RefreshAccessTokenError"` và đẩy ra `session.error`.
- [x] `frontend/apps/teller-portal/src/auth.ts`: áp dụng tương tự.
- [x] Cả 2 portal: `getServerAccessToken()` tự refresh khi access token sắp hết hạn; toàn bộ server page kiểm tra `session.error === "RefreshAccessTokenError"` để redirect `/login`.
- [x] Đã xóa `console.log("getServerAccessToken", { token });` trong `frontend/apps/internet-banking/src/lib/server-session.ts`.
- [x] Unit test cho helper refresh (`frontend/packages/auth-utils/test/keycloak-refresh.test.mjs`).

---

## 2. Đồng bộ Keycloak realm & script seed (Reproducible Local Setup)

**Phạm vi:**
- [x] `deploy/local/keycloak/realm-core-banking.json`: thêm `core-banking-teller` (`:3002`), `core-banking-admin` (`:3001`) kèm 3 audience mappers (`account-service`, `identity-service`, `identity-provisioner`), `branch-service` (bearer-only + role `branch-reference-reader`), và service account `account-service-branch-reader` (audience `branch-service`, secret placeholder).
- [x] `deploy/local/seed-user-provisioning-staff.sh`: nâng lên `BANK_TELLER` v2 (`20000000-0000-4000-8000-000000000003`) & `BRANCH_MANAGER` v2 (`20000000-0000-4000-8000-000000000004`), ưu tiên `LOCAL_BRANCH_ID`, bổ sung direct grants `account-opening:*`.
- [x] Kiểm tra JSON hợp lệ + bash `-n` + mở rộng `frontend/test/keycloak-client.test.mjs`.

---

## 3. Hoàn tất Phase 4 trong `feature-spec.md` (Tests, CI, Docs & Hikari local)

**Phạm vi:**
- [x] `AccountOpeningEndpointIntegrationTests.java`: giữ test concurrency (2 approve đồng thời → 1 `200`, 1 `409`) và bổ sung 3 IT cho branch client (`missingBranchReturns422AndCreatesNoRequest`, `inactiveBranchReturns422AndCreatesNoRequest`, `branchServiceUnavailableReturns503AndCreatesNoRequest`).
- [x] `.github/workflows/ci.yml`: đã kiểm tra phủ đầy đủ backend (`account-service`, `identity-service`, `identity-provisioner`, …) và frontend (`@corebank/api-contracts`, `@corebank/auth-utils`, `internet-banking`, `admin-portal`, `teller-portal`).
- [x] Hạ `spring.datasource.hikari.maximum-pool-size: 4` (`minimum-idle: 1`) trong `application-local.yml` cho toàn bộ 13 backend services có datasource (tạo mới cho `identity-provisioner` và `service-template`).
- [x] Cập nhật `docs/specifications/account/account-opening.md`: cập nhật trạng thái Phase 1–4 và thêm **Mục 16 (Runbook ngắn gọn)**.

---

## 4. Dọn code & kiểm chứng

**Phạm vi:**
- [x] Xóa `console.log("session", session);` trong `frontend/apps/teller-portal/src/app/user-provisioning/page.tsx`.
- [x] Xóa dòng `signIn` dư trong `frontend/apps/teller-portal/src/auth.ts` (hết warning ESLint).
- [x] Xóa `console.log("getServerAccessToken", { token });` trong `frontend/apps/internet-banking/src/lib/server-session.ts`.
- [x] Kiểm thử `account-service` `mvn verify`, frontend `test`/`lint`/`typecheck`, và cập nhật `graphify`.
- [x] Commit các thay đổi sau khi bạn xác nhận.
