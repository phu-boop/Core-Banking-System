# Docker Image & GHCR Specification (TO-BE)

> **Trạng thái:** DESIGN (read-only). Chưa tạo/sửa Dockerfile, workflow hay manifest nào.

## 1) AS-IS evidence
- **13 Dockerfile backend** (`services/*/Dockerfile`, kể cả `service-template`): tất đều `COPY target/<service>.jar ...`, **không multi-stage**, **không tự build từ source**, base `eclipse-temurin:21-jre` **không pin digest**, hầu hết dùng `ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]` (`party-service` không có `-XX:MaxRAMPercentage` và không `EXPOSE`; `branch-service`/`corporate-service` `EXPOSE 8080` trong khi K8s `SERVER_PORT` 8082/8083).
- `.github/workflows/ci.yml` (`workspace-verify`): `./mvnw -B -ntp clean verify` rồi vòng lặp `docker build --tag core-banking/${service_name}:ci "$service_dir"` cho mọi `services/*/Dockerfile` → **chỉ kiểm tra build, không push registry**.
- `deploy/local/setup-minikube-local.sh:68-74`: build 12 image `:ci` rồi `minikube image load`.
- `deploy/kubernetes/local/*.yaml`: `image: core-banking/<svc>:ci`, `imagePullPolicy: IfNotPresent`, **không có `imagePullSecrets`**.
- **Không có Dockerfile** cho 3 frontend apps; **không có Dockerfile** cho `identity-provisioner`.
- Không có `.dockerignore` cho service directory; không có SBOM/signing/Trivy image scan; không có GHCR publish workflow.

**Kết luận:** Dockerfile hiện tại **chưa đáp ứng trực tiếp GHCR deployment** (thiếu registry namespace, tag bất biến, auth pull, scan, immutable ref). Tuy nhiên chúng **đã tương thích** với mô hình "CI build JAR → Docker đóng gói JAR → push GHCR" với thay đổi tối thiểu.

## 2) TO-BE image lifecycle

```mermaid
flowchart LR
    SRC[Git commit SHA] --> CI[CI hosted runner\nMaven clean verify\nunit/integration tests]
    CI --> JAR[target/service.jar\nbuild artifact]
    JAR --> DBUILD[docker buildx build\ncontext = service dir\n.bin/ .dockerignore]
    DBUILD --> SCAN[Trivy image scan\nHIGH/CRITICAL gate\n+ SBOM]
    SCAN -->|pass| PUSH[Push GHCR\nghcr.io/OWNER/svc:sha-SHORT_SHA\n+ OCI labels/provenance]
    PUSH --> DIGEST[Capture immutable digest\nimage-digests.json artifact]
    DIGEST --> CD[CD self-hosted runner\nkubectl set image ...@sha256:...\nimagePullSecrets: ghcr-pull]
    CD --> K8S[Minikube pulls from GHCR]
    SCAN -->|fail| STOP[Block publish\nnotify Developer]
```

### Quy tắc bắt buộc
| Quy tắc | Lý do |
|---|---|
| **Deployment identity = `sha-<gitsha>` hoặc `@sha256:<digest>`** | Tái tạo được chính xác, audit được, tránh drift |
| **KHÔNG dùng `:latest`, `:ci`, `:main` làm deployment identity** | Mutable tag gây "cùng tag khác nội dung", rollback không chắc chắn |
| **Ưu tiên deploy theo digest** (`ghcr.io/<owner>/<svc>@sha256:...`) | Bất biến tuyệt đối; tag `sha-...` chỉ để con người đọc |
| **Mỗi image ứng với 1 commit + 1 lần CI pass + 1 lần Trivy pass** | Supply-chain gate |
| **Không đẩy image từ PR/fork** | Chỉ push từ `push main` / `release tag` sau CI, với `permissions: packages: write` |
| **Không nhúng secret vào image/layers/ENV tĩnh** | Runtime inject qua K8s Secret |

### Tagging & retention (TO-BE)
- `ghcr.io/<owner>/<service>:sha-<7..12 char git sha>` (immutable theo commit).
- Optional: `ghcr.io/<owner>/<service>:main-<YYYYMMDD-HHMM>` chỉ để tham chiếu, **không** dùng trong manifest deploy.
- GHCR package retention/immutable tag settings: **UNKNOWN** (phụ thuộc org policy, cần Developer xác nhận).

## 3) Hai lựa chọn build Dockerfile — khuyến nghị Phương án A

| | **Phương án A (khuyến nghị): giữ prebuilt JAR** | **Phương án B: multi-stage Maven trong Dockerfile** |
|---|---|---|
| Cách làm | CI build JAR (`./mvnw clean verify`) → `docker build` copy `target/*.jar` | `FROM maven:3.9-eclipse-temurin-21 AS build` → `mvn package` → `FROM eclipse-temurin:21-jre` |
| Ưu điểm | Thay đổi nhỏ nhất; tận dụng Maven cache của CI; không build lặp | Dockerfile tự chứa toàn bộ build, chạy độc lập |
| Nhược điểm | Cần đảm bảo JAR được build **trong cùng job** với docker build | Tăng thời gian build, cần `${GITHUB_TOKEN}`/Maven settings cho private deps, cache Docker phức tạp hơn |
| Phù hợp AS-IS | **Cao** (đúng thiết kế 13 Dockerfile hiện có) | Thấp (phải viết lại 13 Dockerfile) |

**Phương án A là mặc định TO-BE.** Mọi thay đổi Dockerfile ở Phase 2 chỉ là hardening (xem mục 6), không đổi mô hình đóng gói. Nếu sau này cần self-contained image mới chuyển sang B.

## 4) GHCR authentication & Kubernetes pull

```mermaid
sequenceDiagram
    participant GH as GitHub Actions (publish)
    participant GHCR as GHCR
    participant STD as GitHub Secrets
    participant RUN as Self-hosted runner (CD)
    participant K8S as Minikube

    GH->>GHCR: docker login ghcr.io -u ${{ github.actor }} -p ${{ secrets.GITHUB_TOKEN }} (packages: write)
    GH->>GHCR: push image sha-<sha>, capture digest
    STD->>RUN: GHCR_PULL_TOKEN (PAT classic read:packages / fine-grained read)
    RUN->>K8S: kubectl create secret docker-registry ghcr-pull \
      --docker-server=ghcr.io --docker-username=<owner> --docker-password=$GHCR_PULL_TOKEN
    K8S->>GHCR: imagePullSecrets: [ghcr-pull] → pull @sha256:...
```

- **Push:** `GITHUB_TOKEN` với `permissions: packages: write` (cùng owner/repo). Không dùng PAT để push nếu không bắt buộc.
- **Pull từ local cluster:** theo tài liệu GitHub Packages, GHCR yêu cầu token để pull private/internal package (`read:packages`; GitHub Packages ghi nhận PAT classic được hỗ trợ) → tạo `ghcr-pull` (type `kubernetes.io/dockerconfigjson`) **từ GitHub Secret lúc deploy**, không commit vào Git, không bake vào image, không log giá trị token.
- **Nếu image public:** vẫn nên giữ `imagePullSecrets` để tránh rate-limit và sẵn sàng chuyển private.
- **Luân chuyển:** đặt lịch rotate `GHCR_PULL_TOKEN`, tối thiểu khi có thay đổi thành viên repo/org.

## 5) Phạm vi image cần bổ sung (GAP)
| Đối tượng | AS-IS | TO-BE |
|---|---|---|
| 12 backend đã có K8s manifest | Dockerfile có, image `:ci` | Giữ Dockerfile (hardening), tag `sha-<sha>` + digest, `imagePullSecrets` |
| `api-docs-service` | Có Dockerfile + manifest | Như trên |
| `audit-service`, `reporting-service` | Có Dockerfile + manifest nhưng **chưa có job riêng** trong `ci.yml` (được build qua vòng lặp `workspace-verify`) | Thêm coverage rõ ràng trong CI matrix/publish |
| `identity-provisioner` | **Không Dockerfile**, không manifest | **UNKNOWN**: quyết định có deploy runtime không; nếu có → thêm Dockerfile + manifest |
| 3 Frontend apps | **Không Dockerfile**, không manifest | Multi-stage Node build → `next start`, non-root, runtime env cho `AUTH_URL`/`AUTH_KEYCLOAK_ISSUER`/`AUTH_SECRET`; **lưu ý** Next.js có thể inline `NEXT_PUBLIC_*` lúc build, nên cấu hình public URL phải được truyền đúng lúc build hoặc dùng runtime config |

## 6) Dockerfile hardening checklist (Phase 2 — chưa áp dụng)
- [ ] Pin base image theo digest: `FROM eclipse-temurin:21-jre@sha256:<pinned>` (và `node:...-alpine@sha256:` cho frontend).
- [ ] Thêm `.dockerignore` (loại `.git`, `target` cũ khi build từ context sạch, `node_modules`, `.next`, `.env*`).
- [ ] Đồng bộ `EXPOSE` với `SERVER_PORT` của K8s (`branch-service` 8082, `corporate-service` 8083), thêm `EXPOSE 8081` cho `party-service`.
- [ ] Thêm `-XX:MaxRAMPercentage=75.0` (hoặc `-Xmx` rõ ràng) cho `party-service` để khớp các service khác, **chỉ có ý nghĩa an toàn khi có memory limit** (xem [`resource-optimization.md`](./resource-optimization.md)).
- [ ] Đảm bảo `USER 10001` và không chứa secret; xác minh JAR ownership/readable bởi non-root.
- [ ] Gắn OCI labels: `org.opencontainers.image.source`, `.revision`, `.created`, `.version`.
- [ ] Trivy image scan ở CI (severity HIGH/CRITICAL, có `.trivyignore` được review nếu cần) + xuất SBOM (SPDX/CycloneDX).
- [ ] Tùy chọn Phase 7: ký image bằng cosign/sigstore và xác minh trước deploy.

## 7) Component responsibilities
| Thành phần | Trách nhiệm |
|---|---|
| Maven CI job | Biên dịch, test, tạo `target/<svc>.jar` duy nhất cho image |
| Docker Buildx | Build image từ JAR + Dockerfile đã pin digest, export digest |
| Trivy | Scan OS + JAR dependency + SBOM, chặn publish nếu fail gate |
| GHCR | Lưu trữ image bất biến theo SHA/digest, kiểm soát quyền |
| CD runner | Tạo `ghcr-pull` Secret, deploy digest ref, ghi log digest đã deploy |
| Developer | Duyệt retention/immutability policy, rotate token |

## 8) Risks
| Rủi ro | Giảm thiểu |
|---|---|
| `:ci` + `IfNotPresent` vẫn sót trong manifest →deploy nhầm image cũ local | Phase 3 đổi sang digest ref + `imagePullPolicy` rõ ràng; smoke kiểm tra image ID |
| `GITHUB_TOKEN` có quyền rộng | `permissions` tối thiểu theo job; `contents: read`, `packages: write` chỉ ở publish job |
| Token pull lộ trong shell history/log runner | Inject từ Secret, mask, không `set -x` khi dùng token, xoá `docker/config.json` sau job |
| Base image không pin → supply chain drift | Pin digest + Dependabot/renovate (Phase 7) |
| Frontend build-time env lệch với runtime HTTPS | Xác định rõ biến build-time vs runtime trước Phase 4 (liên quan Cloudflare hostname) |

## 9) Checklist & Acceptance Criteria
**Checklist**
- [ ] Chọn Phương án A (prebuilt JAR) được Developer xác nhận.
- [ ] Xác nhận owner/organization GHCR và visibility (private khuyến nghị).
- [ ] Xác nhận quyết định `identity-provisioner` & frontend containerization.

**Acceptance Criteria**
- [ ] Mọi image publish có tag `sha-<sha>` và digest được lưu thành artifact.
- [ ] Trivy scan chạy cho từng image; HIGH/CRITICAL block publish.
- [ ] Không có `:latest`/`:ci` trong manifest deployment TO-BE.
- [ ] `ghcr-pull` tồn tại trong cluster; pod pull thành công image `@sha256:` từ GHCR sau khi xoá image local.
- [ ] Không có secret/token nào trong Git, Dockerfile, image layer hay log workflow.
