#!/usr/bin/env python3
"""Scale-to-zero autoscaler for judge workers (Python 3.10+, standard library only).

Every few seconds it reads the Redis consumer group of the submission stream and starts enough
worker instances for the backlog. Workers stop themselves after WORKER_IDLE_SHUTDOWN without work
(see IdleShutdown.java), so this script only ever scales UP; an empty queue ends with 0 workers.

Backends:
  systemd  starts judge-worker@<n>.service instances (infrastructure/systemd/judge-worker@.service)
  compose  runs `docker compose up -d --scale judge-worker=<n>` (infrastructure/docker/compose.prod.yml)

Environment:
  REDIS_HOST, REDIS_PORT, REDIS_PASSWORD, REDIS_USERNAME   Redis connection (TLS not supported here)
  REDIS_SUBMISSION_STREAM (judge:submissions:v1), WORKER_GROUP (judge-workers)
  AUTOSCALER_BACKEND (systemd), AUTOSCALER_MIN (0), AUTOSCALER_MAX (2),
  AUTOSCALER_JOBS_PER_WORKER (4), AUTOSCALER_INTERVAL (5), AUTOSCALER_ONCE (unset)
  AUTOSCALER_COMPOSE_ARGS  extra args for the compose backend, e.g. "--env-file .env -f compose.yml -f compose.prod.yml"
"""
from __future__ import annotations

import logging
import math
import os
import shlex
import socket
import subprocess
import time

LOG = logging.getLogger("judge-autoscaler")


class RedisError(Exception):
    pass


class Redis:
    """Just enough RESP2 to run AUTH, XINFO GROUPS and XLEN."""

    def __init__(self, host: str, port: int, password: str | None, username: str | None, timeout: float = 3.0):
        self.sock = socket.create_connection((host, port), timeout=timeout)
        self.file = self.sock.makefile("rb")
        if password:
            self.call(*(["AUTH", username, password] if username else ["AUTH", password]))

    def close(self) -> None:
        try:
            self.file.close()
        finally:
            self.sock.close()

    def call(self, *args: str):
        payload = [f"*{len(args)}\r\n".encode()]
        for arg in args:
            data = str(arg).encode()
            payload.append(b"$%d\r\n%s\r\n" % (len(data), data))
        self.sock.sendall(b"".join(payload))
        return read_reply(self.file)


def read_reply(file):
    line = file.readline()
    if not line:
        raise RedisError("connection closed")
    kind, rest = line[:1], line[1:-2]
    if kind == b"+":
        return rest.decode()
    if kind == b"-":
        raise RedisError(rest.decode())
    if kind == b":":
        return int(rest)
    if kind == b"$":
        length = int(rest)
        if length < 0:
            return None
        data = file.read(length + 2)
        return data[:-2].decode(errors="replace")
    if kind == b"*":
        count = int(rest)
        return None if count < 0 else [read_reply(file) for _ in range(count)]
    raise RedisError(f"unexpected reply type {kind!r}")


def group_backlog(redis: Redis, stream: str, group: str) -> int:
    """Entries not yet delivered (lag) plus delivered but unacknowledged (pending)."""
    try:
        groups = redis.call("XINFO", "GROUPS", stream)
    except RedisError as error:
        if "no such key" in str(error).lower():
            return 0
        raise
    for raw in groups or []:
        info = dict(zip(raw[0::2], raw[1::2]))
        if info.get("name") != group:
            continue
        pending = int(info.get("pending") or 0)
        lag = info.get("lag")
        if lag is None:  # Redis < 7 or lag unknown: fall back to the stream length as an upper bound
            lag = redis.call("XLEN", stream)
        return pending + int(lag)
    # The group does not exist yet: nothing was consumed, so everything in the stream is waiting.
    return int(redis.call("XLEN", stream))


def desired_workers(backlog: int, per_worker: int, minimum: int, maximum: int) -> int:
    wanted = math.ceil(backlog / per_worker) if backlog > 0 else 0
    return max(minimum, min(maximum, wanted))


class SystemdBackend:
    unit = "judge-worker@{}.service"

    def running(self, maximum: int) -> list[int]:
        active = []
        for index in range(1, maximum + 1):
            result = subprocess.run(["systemctl", "is-active", "--quiet", self.unit.format(index)])
            if result.returncode == 0:
                active.append(index)
        return active

    def scale_up(self, target: int, maximum: int) -> None:
        active = set(self.running(maximum))
        for index in range(1, maximum + 1):
            if len(active) >= target:
                return
            if index not in active:
                LOG.info("starting %s", self.unit.format(index))
                subprocess.run(["systemctl", "start", self.unit.format(index)], check=True)
                active.add(index)


class ComposeBackend:
    def __init__(self, extra: str):
        self.base = ["docker", "compose", *shlex.split(extra), "--profile", "worker"]

    def running(self, maximum: int) -> list[int]:
        out = subprocess.run([*self.base, "ps", "-q", "--status", "running", "judge-worker"],
                             check=True, capture_output=True, text=True).stdout.split()
        return list(range(1, len(out) + 1))

    def scale_up(self, target: int, maximum: int) -> None:
        if len(self.running(maximum)) >= target:
            return
        LOG.info("scaling judge-worker to %d", target)
        subprocess.run([*self.base, "up", "-d", "--no-recreate", "--scale", f"judge-worker={target}", "judge-worker"], check=True)


def main() -> None:
    logging.basicConfig(level=os.environ.get("LOG_LEVEL", "INFO"), format="%(asctime)s %(levelname)s %(message)s")
    stream = os.environ.get("REDIS_SUBMISSION_STREAM", "judge:submissions:v1")
    group = os.environ.get("WORKER_GROUP", "judge-workers")
    minimum = int(os.environ.get("AUTOSCALER_MIN", "0"))
    maximum = int(os.environ.get("AUTOSCALER_MAX", "2"))
    per_worker = max(1, int(os.environ.get("AUTOSCALER_JOBS_PER_WORKER", "4")))
    interval = float(os.environ.get("AUTOSCALER_INTERVAL", "5"))
    backend_name = os.environ.get("AUTOSCALER_BACKEND", "systemd")
    backend = SystemdBackend() if backend_name == "systemd" else ComposeBackend(os.environ.get("AUTOSCALER_COMPOSE_ARGS", ""))

    while True:
        try:
            redis = Redis(os.environ.get("REDIS_HOST", "localhost"), int(os.environ.get("REDIS_PORT", "6379")),
                          os.environ.get("REDIS_PASSWORD"), os.environ.get("REDIS_USERNAME") or None)
            try:
                backlog = group_backlog(redis, stream, group)
            finally:
                redis.close()
            target = desired_workers(backlog, per_worker, minimum, maximum)
            running = len(backend.running(maximum))
            LOG.debug("backlog=%d running=%d target=%d", backlog, running, target)
            if target > running:
                LOG.info("backlog=%d running=%d -> target=%d", backlog, running, target)
                backend.scale_up(target, maximum)
        except (OSError, RedisError, subprocess.CalledProcessError) as error:
            # Never crash: a missed tick only delays scaling; queued submissions stay durable.
            LOG.warning("autoscaler tick failed: %s", error)
        if os.environ.get("AUTOSCALER_ONCE"):
            return
        time.sleep(interval)


if __name__ == "__main__":
    main()
