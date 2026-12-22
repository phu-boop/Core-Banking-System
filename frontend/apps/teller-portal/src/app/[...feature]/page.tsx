import { BlockedFeature } from "@corebank/ui/blocked-feature";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { tellerCapabilities } from "@/lib/capabilities.mjs";
import { notFound, redirect } from "next/navigation";

const navigation = [
  { href: "/", label: "Tổng quan" },
  ...Object.entries(tellerCapabilities).map(([feature, capability]) => ({ href: `/${feature}`, label: capability.title })),
];

export default async function TellerFeaturePage({
  params,
}: {
  params: Promise<{ feature: string[] }>;
}) {
  const session = await auth();
  if (!session) redirect("/login");
  const { feature: path } = await params;
  const content = tellerCapabilities[path.join("/")];
  if (!content) notFound();
  return (
    <ChannelShell
      appName="TELLER PORTAL"
      appDescription="Không gian giao dịch tại quầy"
      navigation={navigation}
      activeHref={`/${path.join("/")}`}
      userName={session.user?.name ?? session.user?.email ?? "Nhân viên"}
      logout={<form action={signOutAction}><button className="bank-button secondary" type="submit">Đăng xuất</button></form>}
    >
      <BlockedFeature
        title={content.title}
        summary={content.summary}
        backendReadiness={content.status}
        reason={content.reason}
        requiredBackendWork={content.requiredBackendWork}
        sections={content.sections}
      />
    </ChannelShell>
  );
}
