import { ChannelShell } from "@corebank/ui/channel-shell";
import { CustomerDirectoryWorkspace } from "@/components/customer-directory-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function CustomersPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={tellerNavigation}
      activeHref="/customers"
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CUSTOMER DIRECTORY</p>
          <h1>Tra cứu khách hàng</h1>
          <p>
            Tìm kiếm hồ sơ khách hàng cá nhân hoặc tổ chức thuộc phạm vi chi nhánh được giao. Kết quả chỉ hiển thị
            thông tin nhận diện tối thiểu theo nguyên tắc bảo vệ dữ liệu.
          </p>
        </div>
      </header>
      <section className="branch-context" aria-labelledby="customers-branch-title">
        <div>
          <strong id="customers-branch-title">Ngữ cảnh chi nhánh</strong>
          <p>
            BFF tự động gắn chi nhánh từ cấu hình server-side (<code>ACCOUNT_OPENING_BRANCH_ID</code> hoặc{" "}
            <code>USER_PROVISIONING_BRANCH_ID</code>). Backend kiểm tra grant <code>party:lookup</code> trên đúng chi nhánh.
          </p>
        </div>
        <span className="status-badge status-warning">SERVER-ENFORCED</span>
      </section>
      <CustomerDirectoryWorkspace />
    </ChannelShell>
  );
}
