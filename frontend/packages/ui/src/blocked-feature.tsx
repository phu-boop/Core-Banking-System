import { StatusBadge } from "./status-badge";

export type BlockedFeatureSection = {
  title: string;
  items: string[];
};

export function BlockedFeature({
  title,
  summary,
  backendReadiness,
  reason,
  requiredBackendWork,
  sections,
}: {
  title: string;
  summary: string;
  backendReadiness: string;
  reason: string;
  requiredBackendWork: string;
  sections: BlockedFeatureSection[];
}) {
  return (
    <div className="blocked-feature-page">
      <header className="page-heading blocked-feature-heading">
        <div>
          <p className="eyebrow">CHI TIẾT NĂNG LỰC</p>
          <h1>{title}</h1>
          <p>{summary}</p>
        </div>
        <div className="blocked-feature-status" aria-label="Trạng thái chức năng">
          <StatusBadge tone="warning">BLOCKED</StatusBadge>
          <StatusBadge>{"Backend: " + backendReadiness}</StatusBadge>
        </div>
      </header>

      <section className="bank-panel blocked-reason" aria-labelledby="blocked-reason-title">
        <div className="panel-heading">
          <h2 id="blocked-reason-title">Vì sao chức năng đang bị khóa</h2>
        </div>
        <p>{reason}</p>
      </section>

      <section className="blocked-scope" aria-labelledby="blocked-scope-title">
        <h2 id="blocked-scope-title">Nội dung trang chức năng</h2>
        <div className="blocked-section-grid">
          {sections.map((section) => (
            <section className="bank-panel blocked-section-card" key={section.title}>
              <h3>{section.title}</h3>
              <ul>
                {section.items.map((item) => <li key={item}>{item}</li>)}
              </ul>
            </section>
          ))}
        </div>
      </section>

      <section className="bank-panel blocked-requirement" aria-labelledby="blocked-requirement-title">
        <div className="panel-heading">
          <h2 id="blocked-requirement-title">Điều kiện cần hoàn tất trước khi mở</h2>
        </div>
        <p>{requiredBackendWork}</p>
      </section>

      <p className="blocked-assurance" role="note">
        Trang này mô tả phạm vi và điều kiện triển khai. Hiện không gọi API nghiệp vụ, không hiển thị dữ liệu mẫu và không gửi giao dịch.
      </p>
    </div>
  );
}
