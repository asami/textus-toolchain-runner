# Commit-readiness follow-up — 2026-11-16

Non-normative maintenance ledger. Discovery: ordinary validated-commit focused review; task: managed PDF repair and Sanpomap runtime/dependency alignment. This journal records follow-up authority, not execution logs or publication acceptance.

## HYG-TCR-001

Status: RESOLVED
Kind: Hygiene
Priority: P3
Location: `src/test/scala/org/simplemodeling/textus/toolchainrunner/ComponentFactorySpec.scala:1`
Discovery date/state: 2026-11-16 / commit-readiness review

The managed PDF spec header replaced the historical Aug. 6, 2026 version with Nov. 16 without preserving the old date as a `*  version` history entry. Restore that historical comment during bounded header maintenance; code and behavior are unchanged.

Boundary and disposition: Restored Aug.6 history during comment-only commit preparation; no runtime effect.
Later task/commit: not assigned; resolved by this commit preparation.

## HYG-TCR-002

Status: OPEN
Kind: Hygiene
Priority: P3
Location: `src/test/scala/org/simplemodeling/textus/toolchainrunner/ComponentFactorySpec.scala`
Discovery date/state: 2026-11-16 / commit-readiness review

PDF executable-spec fixtures retain the repository's existing default temporary-directory pattern, creating retained input/PDF files outside target/. Move fixture work directories under target/toolchain-runner/work and remove owned outputs as bounded test-fixture maintenance.

Boundary and disposition: Existing fixture convention; local litter risk. Separate fixture-maintenance task, outside managed PDF behavior.
Later task/commit: not assigned.

## HYG-TCR-003

Status: OPEN
Kind: Hygiene
Priority: P3
Location: `src/test/scala/org/simplemodeling/textus/toolchainrunner/ComponentFactorySpec.scala`
Discovery date/state: 2026-11-16 / commit-readiness review

The component specification places managed PDF scenarios and the inherited Docker-asset text inspection scenario under one long should section. Add shallow navigable grouping for managed PDF and retained asset checks; reconsider the inherited source-string-only asset scenario when that maintenance boundary is adopted.

Boundary and disposition: Navigation and inherited test maintenance; no current behavior defect. Separate specification maintenance.
Later task/commit: not assigned.

## HYG-TCR-004

Status: OPEN
Kind: Hygiene
Priority: P3
Location: `src/main/car/abi-manifest.json:1`
Discovery date/state: 2026-11-16 / commit-readiness review

CAR lint has no prior released ABI baseline, so automated previous-release ABI comparison remains unverified. Supply the appropriate baseline in a bounded ABI-maintenance task. This review manually observed unchanged public CML signatures and schema fields; the current development commit is not a publication claim.

Boundary and disposition: Automated release comparison remains unverified; separate ABI-baseline task, not a development PDF blocker.
Later task/commit: not assigned.

## DEV-TCR-001

Status: OPEN
Kind: Development Candidate
Priority: P2
Location: `src/main/scala/org/simplemodeling/textus/toolchainrunner/impl/ComponentFactory.scala:146`
Discovery date/state: 2026-11-16 / commit-readiness review

Evaluate migration of renderWebPage to an admitted managed execution capability. The PDF task intentionally leaves this existing operation separate. Dependency: an approved Web-rendering capability/program/input-output contract. Resume only after that contract is admitted. Do not revive ordinary shell execution or add component-owned driver/grant/fallback as a workaround.

Boundary and disposition: Owner: ToolchainRunner with CNCF runtime owner. Target: separately admitted managed Web rendering task; Phase unselected. Existing operation is outside PDF repair.
Later task/commit: not assigned.

## DEV-TCR-002

Status: OPEN
Kind: Development Candidate
Priority: P2
Location: `src/main/scala/org/simplemodeling/textus/toolchainrunner/impl/ComponentFactory.scala; src/main/scala/org/simplemodeling/textus/toolchainrunner/impl/ManagedPdfConversion.scala`
Discovery date/state: 2026-11-16 / commit-readiness review

Assess runtime configuration and filesystem/provider boundaries for ToolchainRunner's inherited environment fallback and caller-selected input/output files. Managed PDF removes unmanaged process execution but preserves the existing artifact I/O contract. Dependency: an approved provider/configuration compatibility contract. Resume after owner admission; do not invent a component-local provider or remove compatibility merely to silence lint.

Boundary and disposition: Owner: ToolchainRunner with CNCF filesystem/configuration owners. Target: separately admitted effect-boundary alignment; Phase unselected. No new file-access authority found in current diff.
Later task/commit: not assigned.

## DEV-TCR-003

Status: OPEN
Kind: Development Candidate
Priority: P3
Location: `src/main/cozy/textus-toolchain-runner.cml:44`
Discovery date/state: 2026-11-16 / commit-readiness review

Evaluate explicit semantic value types for the retained ToolchainArtifactResult string fields when adopting its public result-model evolution. Dependency: CML/codegen and wire-compatibility decision. Resume after that contract is approved; do not change generated/public field types as incidental lint cleanup.

Boundary and disposition: Owner: ToolchainRunner. Target: separately admitted artifact-result modeling task; Phase unselected. Existing wire fields remain unchanged.
Later task/commit: not assigned.
