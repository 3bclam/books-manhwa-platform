# `:repository` — Extension Repository & Health Manager

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 2**).
- **Responsibility:** Official and external repository registration, HTTPS `repository.json` fetching, RFC 8785 Ed25519 signature verification, TOFU external key pinning, compatibility filtering, repository health checks (`HealthCheckStatus`), and WorkManager extension update discovery.
- **Allowed Dependencies:** `:core:model`, `:core:common`, `:core:network`, `:core:security`, `:database`.
- **Specs:** [Repository Spec](../docs/REPOSITORY_SPEC.md), [Security Model](../docs/SECURITY_MODEL.md).
