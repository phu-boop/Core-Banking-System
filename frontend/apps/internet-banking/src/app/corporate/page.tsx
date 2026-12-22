import { BlockedFeature } from "@corebank/ui/blocked-feature";
import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { redirect } from "next/navigation";

export default async function CorporatePage() {
  const session = await auth();
  if (!session) redirect("/login");
  return (
    <InternetBankingShell activeHref="/" userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}>
      <BlockedFeature
        title="Corporate Banking chưa được bật"
        reason="Corporate có API Membership/Mandate và Approval riêng, nhưng chưa xác minh được API khám phá tổ chức của người dùng và luồng approval-to-transfer hoàn chỉnh."
        requiredBackendWork="Bổ sung API khám phá organization/membership theo người dùng, xác minh grant và maker-checker xuyên suốt tới Transfer execution, rồi kiểm thử end-to-end trước khi mở giao diện."
      />
    </InternetBankingShell>
  );
}
