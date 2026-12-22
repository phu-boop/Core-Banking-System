import { AccessState } from "@corebank/ui/access-state";

export default function ForbiddenPage() {
  return <AccessState appName="TELLER PORTAL" kind="forbidden" />;
}
