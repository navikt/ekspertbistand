# syntax=docker/dockerfile:1.7

ARG BUILDER_IMAGE=europe-north1-docker.pkg.dev/cgr-nav/pull-through/nav.no/node:24-dev
ARG RUNNER_IMAGE=europe-north1-docker.pkg.dev/cgr-nav/pull-through/nav.no/node:24-slim
FROM ${BUILDER_IMAGE} AS builder
USER root

ENV NODE_ENV=production
WORKDIR /workspace

RUN corepack enable

COPY pnpm-lock.yaml pnpm-workspace.yaml package.json tsconfig.base.json ./
COPY frontend/soknad/package.json frontend/soknad/
COPY frontend/soknad-server/package.json frontend/soknad-server/

RUN --mount=type=secret,id=NODE_AUTH_TOKEN,required=true \
    NODE_AUTH_TOKEN="$(cat /run/secrets/NODE_AUTH_TOKEN)" && \
    : "${NODE_AUTH_TOKEN:?NODE_AUTH_TOKEN BuildKit secret must not be empty}" && \
    export NODE_AUTH_TOKEN && \
    pnpm_config__auth='{"https://npm.pkg.github.com":{"@navikt":{"authToken":"${NODE_AUTH_TOKEN}"}}}' \
    pnpm install --frozen-lockfile

ARG BASE_PATH=/
ARG VITE_BASE_PATH=/
ARG VITE_ENABLE_MOCKS
ARG VITE_LOKAL_INNLOGGING
ENV BASE_PATH=${BASE_PATH}
ENV VITE_APP_BASE_PATH=${BASE_PATH}
ENV VITE_BASE_PATH=${VITE_BASE_PATH}
ENV VITE_ENABLE_MOCKS=${VITE_ENABLE_MOCKS}
ENV VITE_LOKAL_INNLOGGING=${VITE_LOKAL_INNLOGGING}
COPY frontend ./frontend
RUN if [ ! -d frontend/soknad/dist ]; then \
      pnpm --filter ./frontend/soknad build; \
    fi
RUN pnpm --filter ./frontend/soknad-server build

RUN --mount=type=secret,id=NODE_AUTH_TOKEN,required=true \
    NODE_AUTH_TOKEN="$(cat /run/secrets/NODE_AUTH_TOKEN)" && \
    : "${NODE_AUTH_TOKEN:?NODE_AUTH_TOKEN BuildKit secret must not be empty}" && \
    export NODE_AUTH_TOKEN && \
    pnpm_config__auth='{"https://npm.pkg.github.com":{"@navikt":{"authToken":"${NODE_AUTH_TOKEN}"}}}' \
    pnpm --filter ./frontend/soknad-server deploy --prod --legacy /deploy/server


FROM ${RUNNER_IMAGE} AS runner
ENV NODE_ENV=production
ENV STATIC_DIR=/app/client/dist
ARG VITE_ENABLE_MOCKS
ENV VITE_ENABLE_MOCKS=${VITE_ENABLE_MOCKS}
WORKDIR /app

COPY --from=builder /deploy/server/ ./
COPY --from=builder /workspace/frontend/soknad-server/dist ./dist
COPY --from=builder /workspace/frontend/soknad/dist ./client/dist

USER 65532:65532
ENV PORT=4000
EXPOSE 4000

CMD ["dist/index.js"]
