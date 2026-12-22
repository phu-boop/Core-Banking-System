export function BlockedFeature({
  title,
  reason,
  requiredBackendWork,
}: {
  title: string;
  reason: string;
  requiredBackendWork: string;
}) {
  return (
    <section className="bank-panel blocked-feature" aria-labelledby="blocked-feature-title">
      <span className="feature-state">BLOCKED · BACKEND CAPABILITY REQUIRED</span>
      <h1 id="blocked-feature-title">{title}</h1>
      <p>{reason}</p>
      <div className="blocked-requirement">
        <h2>Cần hoàn thiện trước khi bật</h2>
        <p>{requiredBackendWork}</p>
      </div>
      <p className="blocked-assurance">
        Không gửi yêu cầu nghiệp vụ và không hiển thị dữ liệu giao dịch giả.
      </p>
    </section>
  );
}
