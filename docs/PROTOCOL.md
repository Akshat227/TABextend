# TabExtend Communication Protocol

## Protocol Versioning
- Current Control Protocol Version: `1`
- Minimum Compatible Version: `1`
- Phase 2 Media Test Framing Magic: `TBX1`

## Phase 2 Test Stream Framing (`TBX1` over TCP or Binary WebSocket)

Each video access unit (or codec config SPS/PPS) is prefixed with a 24-byte big-endian header:

| Offset | Size | Field | Description |
|---|---|---|---|
| 0 | 4 | `magic` | ASCII `"TBX1"` (`0x54 0x42 0x58 0x31`) |
| 4 | 4 | `flags` | `bit 0`: keyframe (IDR), `bit 1`: codec config (SPS/PPS), `bit 2`: JSON metadata packet |
| 8 | 4 | `sequence` | Monotonic unsigned 32-bit packet counter |
| 12 | 8 | `captureTimestampUs` | Host monotonic capture timestamp in microseconds |
| 20 | 4 | `payloadLength` | Byte length of following payload (max 8 MiB sanity cap) |
| 24 | `payloadLength` | `payload` | H.264 Annex-B NAL unit(s) or UTF-8 JSON packet |

If a server sends raw H.264 Annex-B without `TBX1` headers, the Phase 2 parser falls back to scanning `0x000001` / `0x00000001` start codes and assembling access units.

## Display-Only Security Rule
No input message types (`TOUCH`, `MOUSE`, `KEY`, `STYLUS`) are defined or accepted. Any unrecognized message type is dropped and recorded as a protocol validation error.
