# Build the MinIO client from its pinned upstream source instead of quay.io.
FROM golang:1.24.12-bookworm AS build

RUN CGO_ENABLED=0 GOBIN=/out go install github.com/minio/mc@RELEASE.2025-08-13T08-35-41Z

FROM alpine:3.21
COPY --from=build /out/mc /usr/local/bin/mc
COPY --from=build /etc/ssl/certs/ca-certificates.crt /etc/ssl/certs/ca-certificates.crt
