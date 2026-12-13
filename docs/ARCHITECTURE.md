# TabExtend Architecture (Phase 1 & Phase 2 Baseline)

## Core Design Principles
1. **Independent Extended Display (No Mirroring):** Windows uses a UMDF 2.x Indirect Display Driver (`IddCx` 1.4+) to expose a true secondary monitor managed via Windows CCD APIs (`QueryDisplayConfig`/`SetDisplayConfig`).
2. **Display-Only Client:** Android acts strictly as an external monitor. Zero touch, mouse, keyboard, or stylus events are serialized or transmitted to Windows.
3. **Local-Only Wireless Transport:** All discovery, signaling, and media travel strictly over the local Wi-Fi LAN without cloud servers or public STUN/TURN.
4. **Legacy-First Compatibility (API 24+):** Verified against **Lenovo TB-8304F1** (MediaTek MT8163B, Mali-T720, 2 GB RAM, Android 7.0 / API 24) while scaling up to modern Android tablets.

## Key Architectural Decisions (ADRs)
- **ADR-001 (Capture Strategy):** Primary capture uses a bounded 3-slot shared GPU texture ring (`ID3D11Texture2D` with `DXGI_RESOURCE_MISC_SHARED_NTHANDLE` + `IDXGIKeyedMutex`) between the Session 0 `IddCx` UMDF driver and user-session `HostCore`, avoiding unreliable `IDXGIOutputDuplication` assumptions on virtual displays while keeping `ICaptureSource` interchangeable.
- **ADR-002 (Phase 2 Decoupled Transport):** `H264StreamReceiver` abstracts transport so Phase 2 validates `MediaCodec` + `SurfaceView` + latency/FPS stats on API 24 over local TCP (`TBX1` framed Annex-B), WebSocket binary, and an on-device H.264 loopback self-test before integrating full WebRTC in Phase 5.
- **ADR-003 (Zero-Bitmap Rendering):** Android decodes directly to `SurfaceView`'s `Surface` (`MediaCodec.configure(format, surface, null, 0)`), eliminating CPU/GPU frame copies and keeping Compose UI out of the render path during active display mode.
