FROM ubuntu:24.04 AS isolate-builder

ARG ISOLATE_VERSION=v2.7
ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    ca-certificates \
    git \
    libcap-dev \
    libseccomp-dev \
    libsystemd-dev \
    pkg-config \
    && rm -rf /var/lib/apt/lists/*

RUN git clone --depth 1 --branch "${ISOLATE_VERSION}" https://github.com/ioi/isolate.git /tmp/isolate \
    && make -C /tmp/isolate install PREFIX=/usr VARPREFIX=/var CONFIGDIR=/etc DESTDIR=/out \
    && rm -rf /tmp/isolate

FROM ubuntu:24.04

ENV DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
    g++ \
    golang-go \
    libcap2 \
    libseccomp2 \
    openjdk-21-jdk-headless \
    python3 \
    rustc \
    && rm -rf /var/lib/apt/lists/*

COPY --from=isolate-builder /out/usr/bin/isolate /usr/bin/isolate
COPY --from=isolate-builder /out/usr/bin/isolate-check-environment /usr/bin/isolate-check-environment
COPY isolate.conf /etc/isolate
COPY entrypoint.sh /usr/local/bin/entrypoint.sh

RUN chmod 4755 /usr/bin/isolate \
    && chmod +x /usr/local/bin/entrypoint.sh \
    && mkdir -p /var/lib/isolate /run/isolate/locks

ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
CMD ["sleep", "infinity"]
