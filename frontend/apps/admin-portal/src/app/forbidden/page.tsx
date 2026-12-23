import { AccessState } from "@corebank/ui/access-state";

export default function ForbiddenPage() {
  return <AccessState appName="ADMIN PORTAL" kind="forbidden" />;
}
