# `:extensions` — Sandboxed Extension API & Runtime

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 2**).
- **Planned Sub-Modules (Phase 2+):**
  - `:extensions:api` — Pure Kotlin contracts (`ExtensionPlugin`, `ChapterPayload`, `ExtensionDescriptor`, `CURRENT_EXTENSION_API_VERSION = 1`).
  - `:extensions:runtime` — `.bmext` bundle verification & extraction, `quickjs-kt` sandbox + declarative JSON pipeline engine, `HostCapabilityBroker`, rate limiting, timeout/memory quotas, circuit-breaker quarantine, and optional `isolatedProcess` isolation.
- **Hard Security Rule:** Arbitrary `.dex` code loading (`DexClassLoader`) is strictly prohibited.
- **Specs:** [Extension API Spec](../docs/EXTENSION_API_SPEC.md), [Security Model](../docs/SECURITY_MODEL.md).
