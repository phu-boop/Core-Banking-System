import { signIn } from "@/auth";
import { channelDeniedCopy } from "@corebank/auth-utils/channel-access";
import { AccessState } from "@corebank/ui/access-state";

async function switchAccount() {
  "use server";
  await signIn("keycloak", { redirectTo: "/" }, { prompt: "login" });
}

export default async function ForbiddenPage({
  searchParams,
}: {
  searchParams: Promise<{ reason?: string }>;
}) {
  const { reason } = await searchParams;
  const copy = reason ? channelDeniedCopy("teller", reason) : null;
  return (
    <AccessState
      appName="TELLER PORTAL"
      kind="forbidden"
      title={copy?.title}
      description={copy?.description}
      action={
        <form action={switchAccount}>
          <button className="bank-button" type="submit">
            Đăng nhập bằng tài khoản khác
          </button>
        </form>
      }
    />
  );
}
