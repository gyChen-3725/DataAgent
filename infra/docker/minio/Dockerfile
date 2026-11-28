# The MinIO community repository is source-only; pin the last security release.
FROM golang:1.24.12-bookworm AS build

# Module proxy is build-arg configurable: the default works from mainland China,
# override with --build-arg GOPROXY=https://proxy.golang.org,direct elsewhere.
ARG GOPROXY=https://goproxy.cn,direct
ENV GOPROXY=${GOPROXY}

RUN CGO_ENABLED=0 GOBIN=/out go install github.com/minio/minio@RELEASE.2025-10-15T17-29-55Z

FROM alpine:3.21
COPY --from=build /out/minio /usr/local/bin/minio
COPY --from=build /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/ca-certificates.crt

EXPOSE 19000 19001
ENTRYPOINT ["/usr/local/bin/minio"]
