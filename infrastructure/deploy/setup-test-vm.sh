#!/usr/bin/env bash
# One-time preparation of a fresh Ubuntu 24.04 VM (OCI Ampere A1 or x86) for a test deployment.
#   sudo infrastructure/deploy/setup-test-vm.sh
# Installs Docker, Java 25 (Temurin), Maven and Python, and pulls the sandbox images.
set -euo pipefail
if [[ $EUID -ne 0 ]]; then echo "Run with sudo" >&2; exit 1; fi
user="${SUDO_USER:-ubuntu}"

apt-get update -q
apt-get install -y -q ca-certificates curl git unzip python3 maven

if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | sh
fi
systemctl enable --now docker
usermod -aG docker "$user"

case "$(uname -m)" in
  aarch64|arm64) jdk_arch=aarch64 ;;
  x86_64) jdk_arch=x64 ;;
  *) echo "Unsupported CPU $(uname -m)" >&2; exit 1 ;;
esac
if [[ ! -x /opt/java/bin/java ]]; then
  mkdir -p /opt/java
  curl -fsSL "https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.1%2B8/OpenJDK25U-jdk_${jdk_arch}_linux_hotspot_25.0.1_8.tar.gz" \
    | tar -xz -C /opt/java --strip-components=1
fi
cat > /etc/profile.d/java25.sh <<'EOF'
export JAVA_HOME=/opt/java
export PATH=/opt/java/bin:$PATH
EOF

for image in eclipse-temurin:21-jdk python:3.13-slim gcc:14; do
  docker pull -q "$image"
done

# Ubuntu images on OCI reject new inbound connections except SSH; allow HTTP/HTTPS for the public step.
if command -v iptables >/dev/null; then
  iptables -C INPUT -p tcp --dport 80 -j ACCEPT 2>/dev/null || iptables -I INPUT 6 -m state --state NEW -p tcp --dport 80 -j ACCEPT
  iptables -C INPUT -p tcp --dport 443 -j ACCEPT 2>/dev/null || iptables -I INPUT 6 -m state --state NEW -p tcp --dport 443 -j ACCEPT
  command -v netfilter-persistent >/dev/null && netfilter-persistent save || true
fi
echo "Done. Log out and back in (so the docker group applies), then continue with the guide."
