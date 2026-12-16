import argparse
import json
import os
import socket
import struct
import sys
import time


class Rcon:
    def __init__(self, host, port, password):
        self.socket = socket.create_connection((host, port), timeout=10)
        self.request_id = 0
        self.send(3, password)
        while True:
            request_id, packet_type, body = self.receive()
            if request_id == -1:
                raise RuntimeError("RCON authentication failed")
            if packet_type == 2:
                if request_id != self.request_id:
                    raise RuntimeError("Unexpected authentication response")
                break

    def exact(self, size):
        result = bytearray()
        while len(result) < size:
            part = self.socket.recv(size - len(result))
            if not part:
                raise EOFError("RCON connection closed")
            result.extend(part)
        return bytes(result)

    def send(self, packet_type, body):
        self.request_id += 1
        packet = struct.pack("<ii", self.request_id, packet_type) + body.encode("utf-8") + b"\0\0"
        self.socket.sendall(struct.pack("<i", len(packet)) + packet)
        return self.request_id

    def receive(self):
        size, = struct.unpack("<i", self.exact(4))
        if not 10 <= size <= 4194304:
            raise RuntimeError("Invalid RCON packet length")
        packet = self.exact(size)
        if packet[-2:] != b"\0\0":
            raise RuntimeError("Invalid RCON packet terminator")
        request_id, packet_type = struct.unpack("<ii", packet[:8])
        return request_id, packet_type, packet[8:-2].decode("utf-8")

    def command(self, command):
        request_id = self.send(2, command)
        response_id, packet_type, body = self.receive()
        if response_id != request_id or packet_type != 0:
            raise RuntimeError("Unexpected RCON response")
        if len(body.encode("utf-8")) >= 4096:
            raise RuntimeError("RCON response exceeds this workload's single-packet limit")
        return body



def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--chunk-x", type=int, default=512)
    parser.add_argument("--chunk-z", type=int, default=512)
    parser.add_argument("--side", type=int, choices=(8, 16), default=8)
    parser.add_argument("--deadline", type=float, default=600)
    parser.add_argument("--stop", action="store_true")
    args = parser.parse_args()
    password = os.environ.get("RCON_PASSWORD")
    if not password:
        parser.error("RCON_PASSWORD must be set")
    if args.deadline <= 0:
        parser.error("--deadline must be positive")
    client = Rcon(args.host, args.port, password)
    x, z = args.chunk_x * 16, args.chunk_z * 16
    end_x, end_z = x + args.side * 16 - 1, z + args.side * 16 - 1
    selection = f"{x} {z} {end_x} {end_z}"
    pending = {(x + dx * 16, z + dz * 16) for dx in range(args.side) for dz in range(args.side)}
    initial = client.command("forceload query")
    if not any(message in initial for message in ("No chunks are marked for force loading", "No force loaded chunks were found")):
        client.socket.close()
        raise RuntimeError("Use a disposable overworld with no existing forced chunks: " + initial)
    started = time.monotonic()
    deadline = started + args.deadline
    try:
        client.socket.settimeout(max(0.001, deadline - time.monotonic()))
        response = client.command("forceload add " + selection)
        if "Marked" not in response or "force loaded" not in response:
            raise RuntimeError("Force-load selection not acknowledged: " + response)
        while pending:
            for cx, cz in sorted(pending):
                remaining = deadline - time.monotonic()
                if remaining <= 0:
                    raise TimeoutError(f"{len(pending)} chunks did not become loaded")
                client.socket.settimeout(remaining)
                result = client.command(f"execute if loaded {cx} 64 {cz}")
                if result.strip() == "Test passed":
                    pending.remove((cx, cz))
            if pending:
                time.sleep(min(0.25, max(0, deadline - time.monotonic())))
        elapsed = time.monotonic() - started
        client.socket.settimeout(120)
        saved = client.command("save-all flush")
        if "Saved the game" not in saved:
            raise RuntimeError("Save completion not acknowledged: " + saved)
        print(json.dumps({"chunks_confirmed_loaded": args.side ** 2, "elapsed_seconds": elapsed,
                          "chunks_per_second": args.side ** 2 / elapsed,
                          "chunk_origin": [args.chunk_x, args.chunk_z],
                          "timing": "forceload submission through final positive loaded check; includes polling overhead; excludes authentication, preflight and save"}))
    finally:
        original_failure = sys.exc_info()[0] is not None
        client.socket.close()
        cleanup = None
        try:
            cleanup = Rcon(args.host, args.port, password)
            cleanup.socket.settimeout(120)
            removed = cleanup.command("forceload remove " + selection)
            if "Unmarked" not in removed:
                raise RuntimeError("Cleanup not acknowledged: " + removed)
        except (OSError, EOFError, RuntimeError) as error:
            print(f"Force-load cleanup failed; remove selection {selection} manually: {error}", file=sys.stderr)
            if not original_failure:
                raise
        finally:
            if cleanup is not None:
                cleanup.socket.close()
    if args.stop:
        stopper = Rcon(args.host, args.port, password)
        try:
            stopper.send(2, "stop")
        finally:
            stopper.socket.close()


if __name__ == "__main__":
    main()
