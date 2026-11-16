# Managed PDF execution

PDF conversion needs runtime authorization to execute the Textus toolchain.
`convertSvgToPdf` and `convertSvgPagesToPdf` submit one logical capability request;
the host installs its program, limits, image templates, grant and driver. This
keeps executable selection and process lifecycle under CNCF UnitOfWork control.
The public operation and ToolchainRunner SPI result fields remain unchanged.

## Request and bounded input

The capability ID is `toolchain-svg-pages-to-pdf`. Its request argument vector is
`[selectedImage, "svg-pages-to-pdf", "--out", "/dev/stdout", "page-001.svg", ...]`.
Inputs preserve caller page order and are materialized by CNCF as input files
named `page-001`, `page-002`, etc., at corresponding WorkArea-relative paths
`page-001.svg`, `page-002.svg`, etc. The request has no working-directory override,
no output declarations, no host root and no component-selected environment.

The component accepts one to sixteen nonempty readable input files, reads at
most 16 MiB per SVG, and rejects aggregate input above 64 MiB. Missing,
unreadable, empty, oversized or invalid paths return `invalid-input` before any
process request. The final output path is used only after successful conversion.

The selected image keeps the operation/configuration/environment/default
precedence. An image value is usable only when an exact runtime template permits
it. The legacy `dockerCommand` field accepts absence or literal `docker` only;
an empty value, alternate executable path or command is invalid input.
A nonempty `workDir` is also invalid input because the runtime owns its WorkArea.
These fields remain in CML and SPI signatures for wire compatibility.

## Host program and grant

A runtime host installs a finite program definition and a grant for the actual
`ToolchainRunner` component. Components never install a program, grant or driver.
The fixed Docker argument prefix is `run`, `--rm`, `--network`, `none`, `--mount`,
`type=bind,src=.,target=/work,readonly`, `-w`, `/work`. The Docker driver's current
directory is the runtime WorkArea; the relative bind exposes its input files
read-only inside the container. PDF output goes to `/dev/stdout`, so conversion
requires no writable container mount or output artifact declaration.

The following complete V1 JSON plan authorizes one or two pages for one literal
image. The host selects its installed absolute Docker executable and verifies the
image contract before installing the plan. `allowedInputFiles` lists every
permitted input name and relative path. To authorize more pages, enumerate exact
ordered literal vectors and all corresponding input paths up to sixteen pages;
keep the finite bounds. This capability does not authorize arbitrary Docker
commands or arbitrary images.

```json
{
  "schema": "cncf.runtime-process-execution.v1",
  "programs": [
    {
      "capability": "toolchain-svg-pages-to-pdf",
      "identity": "toolchain-svg-pages-to-pdf",
      "executable": "/usr/local/bin/docker",
      "fixedArguments": [
        "run", "--rm", "--network", "none", "--mount",
        "type=bind,src=.,target=/work,readonly", "-w", "/work"
      ],
      "argumentTemplates": [
        [
          {"literal": "ghcr.io/asami/cozy-toolchain:0.2.24-SNAPSHOT"},
          {"literal": "svg-pages-to-pdf"}, {"literal": "--out"},
          {"literal": "/dev/stdout"}, {"literal": "page-001.svg"}
        ],
        [
          {"literal": "ghcr.io/asami/cozy-toolchain:0.2.24-SNAPSHOT"},
          {"literal": "svg-pages-to-pdf"}, {"literal": "--out"},
          {"literal": "/dev/stdout"}, {"literal": "page-001.svg"},
          {"literal": "page-002.svg"}
        ]
      ],
      "limits": {
        "launchTimeoutMillis": 10000,
        "executionTimeoutMillis": 120000,
        "terminationGraceMillis": 5000,
        "stdinBytes": 1,
        "stdoutBytes": 67108864,
        "stderrBytes": 1048576,
        "argumentCount": 32,
        "argumentBytes": 8192,
        "artifactCount": 1,
        "artifactBytes": 1,
        "workAreaBytes": 67108864
      },
      "environment": {},
      "allowedArtifacts": [],
      "allowedInputFiles": {
        "page-001": "page-001.svg",
        "page-002": "page-002.svg"
      },
      "allowsWorkingDirectory": false
    }
  ],
  "grants": [
    {
      "componentId": "org.simplemodeling.textus.ToolchainRunner",
      "capabilities": ["toolchain-svg-pages-to-pdf"]
    }
  ]
}
```

A 64 MiB stdout bound is recommended so real map PDFs around 6 MiB fit without
truncation. A stricter runtime bound remains authoritative and may reject a
conversion. The host must provide any fixed environment needed by its Docker
installation; operation parameters cannot select that environment.

## Completion and failure

Only `Exited(0)` with untruncated stdout and stderr, a complete stdout byte count
of at most 64 MiB, and actual stdout bytes beginning with ASCII `%PDF-` can produce
a successful artifact. Validation precedes creating or replacing the requested
output. Nonzero exit, launch failure, timeout, cancellation, unconfirmed
termination, output/artifact limits, truncated capture and invalid PDF bytes
produce `execution-failed` and preserve any existing output. Diagnostics identify
the terminal outcome without echoing executable paths, command vectors or
captured stdout/stderr.

Unconfigured admission, unknown capabilities, missing grants and unapproved
images remain structured CNCF failures. There is no shell or direct-process
fallback. `renderWebPage` retains its existing rendering path; migration of that
operation is a separate responsibility.

The managed action and SPI contracts are specified by
[`ComponentFactorySpec`](../../src/test/scala/org/simplemodeling/textus/toolchainrunner/ComponentFactorySpec.scala)
using an inherited parent runtime scope and a deterministic Process Execution
driver, without Docker or network access.
