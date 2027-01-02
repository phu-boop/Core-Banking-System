import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { CustomerProfilePanel } from "@/components/customer-profile-panel";
import { redirect } from "next/navigation";

export default async function ProfilePage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const issuer = process.env.AUTH_KEYCLOAK_ISSUER?.replace(/\/+$/, "");
  const accountConsoleUrl = issuer ? `${issuer}/account` : null;
  return (
    <InternetBankingShell
      activeHref="/profile"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">CUSTOMER PROFILE</p>
          <h1>Hồ sơ cá nhân</h1>
          <p>
            Xem thông tin tài khoản OIDC, định danh Core Banking (<code>userId</code>, <code>partyId</code>) và các
            quyền hiện có từ <code>identity-service</code>.
          </p>
        </div>
      </header>
      <CustomerProfilePanel
        name={session.user?.name}
        email={session.user?.email}
        accountConsoleUrl={accountConsoleUrl}
      />
    </InternetBankingShell>
  );
}
