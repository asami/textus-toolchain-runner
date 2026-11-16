# Textus Toolchain Runner Reference Manual

Textus Toolchain Runner is the CNCF component boundary for commands provided by
the Textus toolchain Docker image. PDF operations submit the host-managed
`toolchain-svg-pages-to-pdf` capability. The runtime owns the executable,
admission, limits and WorkArea; calling components consume the operation or SPI.

## Operations

- `Toolchain.convertSvgToPdf` converts one SVG into one PDF.
- `Toolchain.convertSvgPagesToPdf` converts ordered SVG pages into one PDF.
- `Toolchain.renderWebPage` renders an HTTP(S) page through Playwright.

The generated CML help is the authoritative input and output schema:
`src/main/cozy/textus-toolchain-runner.cml`.

## Conversion Failures

Successful conversions and locally classified input/process failures return a
record containing `valid`. A failed record sets `valid: false` and can include
`failureKind`:

- `invalid-input` means the SVG path or operation input must be corrected.
- `execution-failed` means the configured Docker/toolchain command failed or
  returned an incomplete or invalid PDF capture.

Runtime admission refusals (unconfigured capability, missing grant or unapproved
image) propagate as structured CNCF Consequence failures rather than these
records. Consumers must handle both the structured failure and record result.

`failureKind` is optional for compatibility with results from earlier component
releases. Consumers must retain a safe generic failure path when it is absent.
The provider-neutral `ToolchainRunner` SPI preserves it in
`ToolchainArtifactResponse.metadata.failureKind`.

## Configuration

The default image is `ghcr.io/asami/textus-toolchain:latest`. Override it with
`textus.toolchain-runner.docker.image` or the relevant operation input when an
assembly provides a reviewed alternative image. For PDF conversion, the selected
image must also match an exact host argument template. The host must install the
finite capability program and a grant for
`org.simplemodeling.textus.ToolchainRunner`. Ordered SVG files enter a read-only
managed WorkArea mount; bounded stdout carries the PDF.

The retained `dockerCommand` input accepts absence or literal `docker` only;
a nonempty `workDir` override is invalid input. There is no shell fallback.
See the [managed PDF execution specification](https://github.com/asami/textus-toolchain-runner/blob/main/docs/spec/managed-pdf-execution.md)
for the complete host plan, limits and one/two-page templates.
`renderWebPage` retains its separate existing execution path.

## Related Guide

The component user guide documents CLI examples, direct Docker use, and the
browser-rendering workflow at `/man/textus-toolchain-runner/user-guide.md`.
