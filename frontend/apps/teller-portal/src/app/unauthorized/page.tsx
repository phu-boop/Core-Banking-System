import { AccessState } from "@corebank/ui/access-state";

export default function UnauthorizedPage() {
  return <AccessState appName="TELLER PORTAL" kind="unauthorized" />;
}
