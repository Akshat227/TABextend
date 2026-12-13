#!/usr/bin/env python3
"""
TabExtend Phase 2 H.264 Test Server (Windows/Linux/macOS)

Streams an H.264 Annex-B test pattern (via ffmpeg) or an existing .h264 file
over TCP using the TabExtend TBX1 24-byte frame header so you can verify the
Android MediaCodec + SurfaceView receiver over local Wi-Fi.

Usage:
  python test_h264_server.py --port 54120 --width 1280 --height 800 --fps 30
  python test_h264_server.py --port 54120 --file sample.h264 --fps 30
"""
import argparse
import shutil
import socket
import struct
import subprocess
import sys
import time
from typing import Iterator

TBX_MAGIC = b"TBX1"
FLAG_KEYFRAME = 1 << 0
FLAG_CONFIG = 1 << 1


def split_annex_b_access_units(stream: Iterator[bytes]) -> Iterator[bytes]:
    buf = bytearray()
    start_code_4 = b"\x00\x00\x00\x01"
    start_code_3 = b"\x00\x00\x01"

    def find_start(data: bytearray, offset: int) -> tuple[int, int]:
        i4 = data.find(start_code_4, offset)
        i3 = data.find(start_code_3, offset)
        if i4 != -1 and (i3 == -1 or i4 <= i3):
            return i4, 4
        if i3 != -1:
            return i3, 3
        return -1, 0

    current_au = bytearray()
    for chunk in stream:
        buf.extend(chunk)
        while True:
            pos, sc_len = find_start(buf, 0)
            if pos == -1:
                break
            next_pos, _ = find_start(buf, pos + sc_len)
            if next_pos == -1:
                break
            nalu = bytes(buf[pos:next_pos])
            del buf[:next_pos]
            nal_type = nalu[sc_len] & 0x1F if len(nalu) > sc_len else 0
            current_au.extend(nalu)
            if nal_type in (1, 5):  # non-IDR or IDR slice ends the access unit
                yield bytes(current_au)
                current_au.clear()
    if current_au:
        yield bytes(current_au)


def ffmpeg_h264_stream(width: int, height: int, fps: int, bitrate_kbps: int) -> Iterator[bytes]:
    if not shutil.which("ffmpeg"):
        raise RuntimeError("ffmpeg not found on PATH; pass --file <path.h264> or install ffmpeg.")
    cmd = [
        "ffmpeg",
        "-hide_banner",
        "-loglevel", "error",
        "-f", "lavfi",
        "-i", f"testsrc2=size={width}x{height}:rate={fps}",
        "-vf", "format=yuv420p",
        "-c:v", "libx264",
        "-profile:v", "baseline",
        "-level", "3.1",
        "-preset", "ultrafast",
        "-tune", "zerolatency",
        "-g", str(fps * 2),
        "-b:v", f"{bitrate_kbps}k",
        "-f", "h264",
        "pipe:1",
    ]
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE)
    assert proc.stdout is not None
    try:
        while True:
            data = proc.stdout.read(32768)
            if not data:
                break
            yield data
    finally:
        proc.terminate()
        proc.wait(timeout=2)


def pack_tbx1(seq: int, payload: bytes, flags: int) -> bytes:
    ts_us = int(time.monotonic_ns() // 1000)
    header = struct.pack(">4sIIQI", TBX_MAGIC, flags, seq, ts_us, len(payload))
    return header + payload


def main() -> int:
    parser = argparse.ArgumentParser(description="TabExtend Phase 2 H.264 TCP Test Server")
    parser.add_argument("--bind", default="0.0.0.0")
    parser.add_argument("--port", type=int, default=54120)
    parser.add_argument("--width", type=int, default=1280)
    parser.add_argument("--height", type=int, default=800)
    parser.add_argument("--fps", type=int, default=30)
    parser.add_argument("--bitrate", type=int, default=4000)
    parser.add_argument("--file", default=None, help="Optional raw .h264 Annex-B file to loop")
    args = parser.parse_args()

    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((args.bind, args.port))
    srv.listen(1)
    print(f"TabExtend Phase 2 Test Server listening on {args.bind}:{args.port} ({args.width}x{args.height}@{args.fps})")

    while True:
        conn, addr = srv.accept()
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        print(f"Client connected from {addr}")
        seq = 0
        try:
            if args.file:
                def file_chunks() -> Iterator[bytes]:
                    while True:
                        with open(args.file, "rb") as f:
                            while chunk := f.read(32768):
                                yield chunk
                src = file_chunks()
            else:
                src = ffmpeg_h264_stream(args.width, args.height, args.fps, args.bitrate)

            frame_interval = 1.0 / max(1, args.fps)
            for au in split_annex_b_access_units(src):
                t0 = time.monotonic()
                flags = FLAG_KEYFRAME if b"\x00\x00\x00\x01\x65" in au or b"\x00\x00\x01\x65" in au else 0
                conn.sendall(pack_tbx1(seq, au, flags))
                seq += 1
                elapsed = time.monotonic() - t0
                if args.file and elapsed < frame_interval:
                    time.sleep(frame_interval - elapsed)
        except (BrokenPipeError, ConnectionResetError, OSError) as exc:
            print(f"Client {addr} disconnected: {exc}")
        finally:
            conn.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
