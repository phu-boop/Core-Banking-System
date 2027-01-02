import { InvalidSecureUrlError, validateSecureUrl } from "@corebank/auth-utils/secure-url";
import { NextResponse } from "next/server";
import { getServerAccessToken } from "@/lib/server-session";

const NO_STORE_HEADERS = { "Cache-Control": "private, no-store" };

type ServiceStatus = "UP" | "DOWN" | "UNAVAILABLE" | "UNCONFIGURED";

type ServiceProbeSpec = {
  id: string;
  label: string;
  domain: string;
  envKey: string;
};

const SERVICES: readonly ServiceProbeSpec[] = [
  { id: "identity-service", label: "Identity Service", domain: "OIDC principal & grants", envKey: "IDENTITY_SERVICE_BASE_URL" },
  { id: "party-service", label: "Party Service", domain: "Customer master data", envKey: "PARTY_SERVICE_BASE_URL" },
  { id: "branch-service", label: "Branch Service", domain: "Branch catalog & scope", envKey: "BRANCH_SERVICE_BASE_URL" },
  { id: "corporate-service", label: "Corporate Service", domain: "Orgs, mandates & approvals", envKey: "CORPORATE_SERVICE_BASE_URL" },
  { id: "identity-provisioner", label: "Identity Provisioner", domain: "Onboarding & role workflow", envKey: "IDENTITY_PROVISIONER_API_BASE_URL" },
  { id: "account-service", label: "Account Service", domain: "Accounts & lifecycle", envKey: "ACCOUNT_API_BASE_URL" },
  { id: "ledger-service", label: "Ledger Service", domain: "Double-entry accounting", envKey: "LEDGER_SERVICE_BASE_URL" },
  { id: "audit-service", label: "Audit Service", domain: "Immutable audit log", envKey: "AUDIT_SERVICE_BASE_URL" },
  { id: "notification-service", label: "Notification Service", domain: "Inbox & email/OTP outbox", envKey: "NOTIFICATION_API_BASE_URL" },
  { id: "transfer-service", label: "Transfer Service", domain: "Retail & corporate transfers", envKey: "TRANSFER_API_BASE_URL" },
  { id: "payment-service", label: "Payment Service", domain: "Interbank payment boundary", envKey: "PAYMENT_SERVICE_BASE_URL" },
  { id: "reporting-service", label: "Reporting Service", domain: "Projections & export jobs", envKey: "REPORTING_SERVICE_BASE_URL" },
  { id: "cash-service", label: "Cash Service", domain: "Teller cash & receipts", envKey: "CASH_SERVICE_BASE_URL" },
];

type ProbeResult = {
  id: string;
  label: string;
  domain: string;
  status: ServiceStatus;
  httpStatus: number | null;
  latencyMs: number | null;
};

async function probeService(spec: ServiceProbeSpec): Promise<ProbeResult> {
  const configured = process.env[spec.envKey]?.trim();
  if (!configured) {
    return { id: spec.id, label: spec.label, domain: spec.domain, status: "UNCONFIGURED", httpStatus: null, latencyMs: null };
  }

  let base: URL;
  try {
    base = validateSecureUrl(configured, spec.envKey, process.env.NODE_ENV === "production");
  } catch (error) {
    if (error instanceof TypeError || error instanceof InvalidSecureUrlError) {
      return { id: spec.id, label: spec.label, domain: spec.domain, status: "UNCONFIGURED", httpStatus: null, latencyMs: null };
    }
    throw error;
  }

  const target = new URL(`${base.pathname.replace(/\/+$/, "")}/actuator/health`, base.origin);
  const startedAt = Date.now();
  try {
    const response = await fetch(target, {
      method: "GET",
      headers: { Accept: "application/json" },
      cache: "no-store",
      redirect: "error",
      signal: AbortSignal.timeout(2_500),
    });
    const latencyMs = Date.now() - startedAt;
    let bodyStatus: string | undefined;
    try {
      const payload = (await response.json()) as unknown;
      if (typeof payload === "object" && payload !== null && "status" in payload) {
        bodyStatus = String((payload as { status?: unknown }).status ?? "").toUpperCase();
      }
    } catch {
      bodyStatus = undefined;
    }

    const status: ServiceStatus = response.ok && (!bodyStatus || bodyStatus === "UP")
      ? "UP"
      : response.status >= 500 || bodyStatus === "DOWN" || bodyStatus === "OUT_OF_SERVICE"
        ? "DOWN"
        : "UNAVAILABLE";

    return {
      id: spec.id,
      label: spec.label,
      domain: spec.domain,
      status,
      httpStatus: response.status,
      latencyMs,
    };
  } catch {
    return {
      id: spec.id,
      label: spec.label,
      domain: spec.domain,
      status: "UNAVAILABLE",
      httpStatus: null,
      latencyMs: Date.now() - startedAt,
    };
  }
}

export async function GET() {
  const token = await getServerAccessToken();
  if (!token) {
    return NextResponse.json({ error: "unauthorized" }, { status: 401, headers: NO_STORE_HEADERS });
  }

  const services = await Promise.all(SERVICES.map(probeService));
  const summary = {
    total: services.length,
    up: services.filter((item) => item.status === "UP").length,
    down: services.filter((item) => item.status === "DOWN").length,
    unavailable: services.filter((item) => item.status === "UNAVAILABLE").length,
    unconfigured: services.filter((item) => item.status === "UNCONFIGURED").length,
  };

  return NextResponse.json(
    { checkedAt: new Date().toISOString(), summary, services },
    { status: 200, headers: NO_STORE_HEADERS },
  );
}
