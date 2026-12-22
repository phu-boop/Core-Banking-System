import { BlockedFeature } from "@corebank/ui/blocked-feature";
import { ChannelShell } from "@corebank/ui/channel-shell";
import { signOutAction } from "@/app/actions";
import { auth } from "@/auth";
import { adminCapabilities } from "@/lib/capabilities.mjs";
import { notFound, redirect } from "next/navigation";

const navigation = [
  { href: "/", label: "Tổng quan" },
  ...Object.entries(adminCapabilities).map(([feature, capability]) => ({ href: `/${feature}`, label: capability.title })),
];

export default async function AdminFeaturePage({
  params,
}: {
  params: Promise<{ feature: string }>;
}) {
  const session = await auth();
  if (!session) redirect("/login");
  const { feature } = await params;
  const content = adminCapabilities[feature];
  if (!content) notFound();
  return (
    <ChannelShell
      appName="ADMIN PORTAL"
      appDescription="Không gian vận hành có kiểm soát"
      navigation={navigation}
      activeHref={`/${feature}`}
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
