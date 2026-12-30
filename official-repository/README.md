# Official Extension Repository Governance

- **Phase 0 Status:** Schemas Defined (`schemas/`); no extension bundles or signing private keys are stored here.
- **Responsibility:** Defines canonical JSON Schema contracts (`schemas/repository-manifest.schema.json` and `schemas/extension-manifest.schema.json`) and release validation rules for the Official Repository (`org.booksmanhwa.official`).
- **Security Rule:** Official repository Ed25519 **private** signing keys MUST NEVER be committed to this repository; only public key IDs/fingerprints and CI validation scripts belong here.
- **Specs:** [Repository Spec](../docs/REPOSITORY_SPEC.md), [Security Model](../docs/SECURITY_MODEL.md).
