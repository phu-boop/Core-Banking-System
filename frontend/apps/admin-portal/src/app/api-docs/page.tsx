import { ChannelShell } from "@corebank/ui/channel-shell";
import { ApiDocsHubWorkspace } from "@/components/api-docs-hub-workspace";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminNavigation } from "@/lib/navigation.mjs";
import { redirect } from "next/navigation";

export default async function ApiDocsPage() {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian quản trị và kiểm soát"
      navigation={adminNavigation}
      activeHref="/api-docs"
      userName={session.user?.name ?? session.user?.email ?? "Quản trị viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <header className="page-heading">
        <div>
          <p className="eyebrow">OPENAPI HUB</p>
          <h1>Tài liệu API hệ thống</h1>
          <p>Duyệt danh sách endpoint OpenAPI trực tiếp từ <code>api-docs-service</code> cho cả 12 nghiệp vụ backend.</p>
        </div>
      </header>
      <ApiDocsHubWorkspace />
    </ChannelShell>
  );
}
