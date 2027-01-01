import assert from "node:assert/strict";
import test from "node:test";
import {
  buildReportQuery,
  normalizeReportType,
  parseExportJob,
  parseReportResponse,
  reportingErrorMessage,
  requestReportingBff,
  validateExportInput,
  validateReportQueryParams,
} from "../src/reporting.mjs";

test("normalizeReportType allowlists supported report types", () => {
  assert.equal(normalizeReportType("account"), "ACCOUNT");
  assert.equal(normalizeReportType("OPERATIONAL"), "OPERATIONAL");
  assert.equal(normalizeReportType("SECRET"), null);
});

test("validateReportQueryParams enforces 31-day maximum range and bounds", () => {
  const valid = validateReportQueryParams(
    new URLSearchParams("from=2027-01-01T00:00:00Z&to=2027-01-15T00:00:00Z&organizationId=org-1&page=2&pageSize=25"),
  );
  assert.deepEqual(valid, {
    organizationId: "org-1",
    from: "2027-01-01T00:00:00Z",
    to: "2027-01-15T00:00:00Z",
    page: 2,
    pageSize: 25,
  });
  assert.match(buildReportQuery(valid), /page=2/);

  assert.equal(
    validateReportQueryParams(new URLSearchParams("from=2027-01-01T00:00:00Z&to=2027-03-01T00:00:00Z")),
    null,
  );
  assert.equal(
    validateReportQueryParams(new URLSearchParams("from=2027-01-10T00:00:00Z&to=2027-01-01T00:00:00Z")),
    null,
  );
});

test("validateExportInput enforces format and exportKey", () => {
  assert.deepEqual(
    validateExportInput({
      exportKey: "exp-1",
      format: "csv",
      from: "2027-01-01T00:00:00Z",
      to: "2027-01-10T00:00:00Z",
    }),
    {
      exportKey: "exp-1",
      format: "CSV",
      from: "2027-01-01T00:00:00Z",
      to: "2027-01-10T00:00:00Z",
    },
  );
  assert.equal(
    validateExportInput({
      exportKey: "exp-1",
      format: "PDF",
      from: "2027-01-01T00:00:00Z",
      to: "2027-01-10T00:00:00Z",
    }),
    null,
  );
});

test("parseReportResponse and parseExportJob validate projection watermark and job metadata", () => {
  const report = {
    reportType: "ACCOUNT",
    rows: [{ accountId: "a-1" }],
    generatedAt: "2027-01-01T00:00:00Z",
    sourceWatermark: "2027-01-01T00:00:00Z",
  };
  assert.deepEqual(parseReportResponse(report), report);
  assert.equal(parseReportResponse({ ...report, sourceWatermark: undefined }), null);

  const job = {
    reportJobId: "11111111-1111-4111-8111-111111111111",
    exportKey: "exp-1",
    reportType: "ACCOUNT",
    format: "CSV",
    status: "ACCEPTED",
    createdAt: "2027-01-01T00:00:00Z",
  };
  assert.deepEqual(parseExportJob(job), job);
  assert.equal(parseExportJob({ ...job, format: "XLSX" }), null);
});

test("browser reporting BFF helper never sends Authorization header", async () => {
  let headers;
  const res = await requestReportingBff("/api/reports/ACCOUNT/exports", {
    method: "POST",
    body: { exportKey: "k1" },
    fetchImpl: async (_url, init) => {
      headers = new Headers(init.headers);
      return new Response(JSON.stringify({ ok: true }), { status: 200 });
    },
  });
  assert.equal(res.ok, true);
  assert.equal(headers.get("Authorization"), null);
  assert.match(reportingErrorMessage("forbidden"), /scope/);
});
