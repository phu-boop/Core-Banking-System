# Build context = frontend/ (monorepo root), e.g.:
# docker build -f frontend/apps/teller-portal/Dockerfile -t <image> frontend/
FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS deps
WORKDIR /app
COPY package.json package-lock.json ./
COPY apps/*/package.json ./apps/
COPY packages/*/package.json ./packages/
RUN npm ci

FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS builder
WORKDIR /app
COPY --from=deps /app/node_modules ./node_modules
COPY . .
ENV NEXT_TELEMETRY_DISABLED=1
ARG APP=teller-portal
RUN npm run build --workspace ${APP}

FROM node:22-alpine@sha256:83d923b3c7447fd998cbada9d918d67f64efc7375a104f4ce681f0e8cd496400 AS runner
WORKDIR /app
ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3002 \
    HOSTNAME=0.0.0.0
RUN addgroup -g 10001 -S nextjs && adduser -u 10001 -S -G nextjs nextjs
ARG APP=teller-portal
COPY --from=builder --chown=10001:10001 /app/apps/${APP}/.next ./apps/${APP}/.next
COPY --from=builder --chown=10001:10001 /app/apps/${APP}/package.json ./apps/${APP}/package.json
COPY --from=builder --chown=10001:10001 /app/package.json ./package.json
COPY --from=builder --chown=10001:10001 /app/packages ./packages
COPY --from=builder --chown=10001:10001 /app/node_modules ./node_modules
USER 10001:10001
EXPOSE 3002
CMD ["npm", "run", "start", "--workspace", "teller-portal"]
