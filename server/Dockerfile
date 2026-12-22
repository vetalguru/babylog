# syntax=docker/dockerfile:1

# The babylog server image: one static Go binary on an empty base.
#
# Targets linux/arm/v7 (QNAP TS-431P, 32-bit ARM) and linux/amd64. Go
# cross-compiles on the build machine, so no emulation is needed; the final
# image has no libc, no shell and no package manager, which also keeps it
# clear of the 32 KB page-size crashes of newer distro userlands on 32-bit
# ARM QNAP models.
#
#   docker buildx build . --platform linux/arm/v7,linux/amd64 \
#     --build-arg VERSION=$(cat ../VERSION) --build-arg COMMIT=$(git rev-parse --short HEAD)

FROM --platform=$BUILDPLATFORM golang:1.26 AS build
ARG TARGETOS
ARG TARGETARCH
ARG TARGETVARIANT
ARG VERSION=dev
ARG COMMIT=unknown
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY . .
RUN GOARM="${TARGETVARIANT#v}" \
    CGO_ENABLED=0 GOOS="$TARGETOS" GOARCH="$TARGETARCH" \
    go build -trimpath \
      -ldflags "-s -w \
        -X github.com/vetalguru/babylog/server/internal/buildinfo.Version=${VERSION} \
        -X github.com/vetalguru/babylog/server/internal/buildinfo.Commit=${COMMIT}" \
      -o /out/babylog ./cmd/babylog \
 && mkdir -p /out/data /out/tmp

FROM scratch
COPY --from=build /out/babylog /babylog
COPY --from=build --chown=65532:65532 /out/data /data
# SQLite writes temporary files (large sorts, VACUUM) to /tmp.
COPY --from=build --chmod=1777 /out/tmp /tmp
USER 65532:65532
ENV BABYLOG_ADDR=:8080 BABYLOG_DATA=/data
EXPOSE 8080
VOLUME ["/data"]
HEALTHCHECK --interval=30s --timeout=5s --retries=3 CMD ["/babylog", "healthcheck"]
ENTRYPOINT ["/babylog"]
