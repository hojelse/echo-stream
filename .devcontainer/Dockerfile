FROM mcr.microsoft.com/devcontainers/java:3-17-trixie

ARG AP_VERSION=4.2
ARG TARGETARCH

RUN set -eux; \
    case "${TARGETARCH}" in \
      amd64) AP_ARCH="x64" ;; \
      arm64) AP_ARCH="arm64" ;; \
      *) echo "Unsupported TARGETARCH: ${TARGETARCH}"; exit 1 ;; \
    esac; \
    AP_TGZ="async-profiler-${AP_VERSION}-linux-${AP_ARCH}.tar.gz"; \
    AP_URL="https://github.com/jvm-profiling-tools/async-profiler/releases/download/v${AP_VERSION}/${AP_TGZ}"; \
    mkdir -p /opt; \
    curl --fail --show-error --silent --location \
      --retry 5 --retry-all-errors \
      --output "/tmp/${AP_TGZ}" \
      "${AP_URL}"; \
    tar -xzf "/tmp/${AP_TGZ}" -C /opt; \
    ln -sfn "/opt/async-profiler-${AP_VERSION}-linux-${AP_ARCH}" /opt/async-profiler; \
    rm -f "/tmp/${AP_TGZ}"