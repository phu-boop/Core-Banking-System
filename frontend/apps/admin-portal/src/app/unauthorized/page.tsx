import { AccessState } from "@corebank/ui/access-state";

export default function UnauthorizedPage() {
  return <AccessState appName="ADMIN PORTAL" kind="unauthorized" />;
}
