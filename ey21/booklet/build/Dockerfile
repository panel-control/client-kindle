# JDK 8 is the oldest pullable JDK image; javac 8 still accepts -source/-target 1.4 (warns "obsolete").
# Kindlet-2.2.jar classes are major version 48 (Java 1.4), so the booklet targets 1.4 (class major 48).
FROM docker.io/library/eclipse-temurin:8-jdk
# KindleTool has no distro package and no Linux release binary, so it is built from source (needed to sign/package the booklet).
RUN apt-get update && apt-get install -y --no-install-recommends git make gcc pkg-config libc6-dev \
      libarchive-dev nettle-dev zlib1g-dev ca-certificates \
 && git clone --depth 1 --branch v1.6.6 https://github.com/NiLuJe/KindleTool.git /tmp/kt \
 && make -C /tmp/kt -j2 \
 && make -C /tmp/kt install \
 && rm -rf /tmp/kt /var/lib/apt/lists/*
