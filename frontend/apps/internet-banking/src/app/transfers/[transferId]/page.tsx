import { auth } from "@/auth";
import { InternetBankingShell } from "@/components/channel";
import { TransferLookup } from "@/components/transfer-lookup";
import { redirect } from "next/navigation";

export default async function TransferStatusPage({
  params,
}: {
  params: Promise<{ transferId: string }>;
}) {
  const session = await auth();
  if (!session || session.error === "RefreshAccessTokenError") redirect("/login");
  const { transferId } = await params;
  return (
    <InternetBankingShell
      activeHref="/transfers/internal"
      userName={session.user?.name ?? session.user?.email ?? "Khách hàng"}
    >
      <header className="page-heading">
        <div><p className="eyebrow">TRANSFER SERVICE</p><h1>Trạng thái chuyển tiền</h1></div>
      </header>
      <TransferLookup transferId={transferId} />
    </InternetBankingShell>
  );
}
