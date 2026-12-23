"use client";

import Link from "next/link";
import { describeProvisioningError } from "@corebank/api-contracts/user-provisioning";

export type ProvisioningErrorState = {
  status: number;
  error: string;
  code?: string;
};

export function ProvisioningErrorNotice({
  error,
}: {
  error: ProvisioningErrorState;
}) {
  return (
    <div className="state-box error" role="alert">
      <strong>{describeProvisioningError(error.error, error.code)}</strong>
      <p className="muted-note">
        HTTP {error.status} · {error.error}
        {error.code ? ` · ${error.code}` : ""}
      </p>
      {error.status === 401 ? (
        <Link className="link-button" href="/login">
          Đăng nhập lại
        </Link>
      ) : null}
    </div>
  );
}
