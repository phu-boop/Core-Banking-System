#!/usr/bin/env bash
set -euo pipefail

issuer="${KEYCLOAK_ISSUER_URI:-http://localhost:8180/realms/core-banking}"
issuer="${issuer%/}"
client_id="${IDENTITY_PROVISIONER_CLI_CLIENT_ID:-identity-provisioner-cli}"

curl --silent --show-error --connect-timeout 3 --max-time 10 \
  --request POST \
  --header "Content-Type: application/x-www-form-urlencoded" \
  --data-urlencode "client_id=${client_id}" \
  --data-urlencode "scope=openid" \
  --write-out $'\n%{http_code}' \
  "${issuer}/protocol/openid-connect/auth/device" |
  node -e '
    let response = "";
    process.stdin.setEncoding("utf8");
    process.stdin.on("data", chunk => response += chunk);
    process.stdin.on("end", () => {
      const separator = response.lastIndexOf("\n");
      const body = response.slice(0, separator);
      const status = response.slice(separator + 1).trim();
      if (status !== "200") {
        console.error(`Device Authorization Grant failed (HTTP ${status || "unknown"}).`);
        process.exitCode = 1;
        return;
      }

      let payload;
      try {
        payload = JSON.parse(body);
      } catch {
        console.error("Device Authorization Grant returned invalid JSON.");
        process.exitCode = 1;
        return;
      }

      const valid =
        typeof payload.device_code === "string" && payload.device_code.length > 0 &&
        typeof payload.user_code === "string" && payload.user_code.length > 0 &&
        typeof payload.verification_uri === "string" && payload.verification_uri.length > 0 &&
        Number.isInteger(payload.expires_in) && payload.expires_in > 0 &&
        Number.isInteger(payload.interval) && payload.interval > 0;
      if (!valid) {
        console.error("Device Authorization Grant response is missing required fields.");
        process.exitCode = 1;
        return;
      }
      console.log("PASS: Keycloak Device Authorization Grant is enabled for the CLI client.");
    });
  '
