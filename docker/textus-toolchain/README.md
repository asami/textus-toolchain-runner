# Textus Toolchain Docker Image

`ghcr.io/asami/textus-toolchain:latest` is the standard Textus toolchain Docker
image for Cozy BoK, SmartDox PDF, and video workflows.

This image can be used in two ways:

- through the `textus-toolchain-runner` CNCF component, which provides the
  component specification, operation results, CallTree/observability, configured
  Docker command selection, and controlled workspace handling;
- directly as a Docker image, for standalone CI jobs, local diagnosis, or tools
  that only need the packaged command-line environment.

The component contract is managed beside the implementation in
`src/main/cozy/textus-toolchain-runner.cml`. This Docker manual is for image
builders and maintainers. The component developer manual is packaged in the CAR
at `/man/{component}` and can be fetched as Markdown at
`/man/{component}/user-guide.md`.

The canonical registry is GitHub Container Registry under the `asami` account:

```text
ghcr.io/asami/textus-toolchain
```

Release tags use `YYYY.MM.DD`. If a same-day rebuild is required, use
`YYYY.MM.DD-N`. The `latest` tag must point only to the latest validated release
image.

Development and pre-release validation can use the current Cozy SNAPSHOT
version as an image tag. Do not push SNAPSHOT tags as validated releases.

## Reusable application-development base

Use this shared base for Textus application and release images:

```dockerfile
FROM ghcr.io/asami/textus-toolchain:base-2026.12.23
```

Docker selects Linux ARM64 or AMD64 from the same GHCR tag. A product Dockerfile
adds its own runtime, CARs, launchers, and AI bundle. Use the same versioned
base while changing those release inputs. `Dockerfile.base` is the recipe for
maintainers updating the shared tools, JDK, or Flutter SDK.

Authenticate to `ghcr.io` with an account that has read access to the package
before pulling or building from this base. GitHub Actions needs package read
access for the workflow repository.

The published index digest is
`sha256:2047a93795a73610c69aecef6717e103ea68c42d5758586d73001a6ce7612a60`.
The SalesOrder Dockerfile pins this digest for release builds.

On the Takumi build host, the qualified P1-01 dependency images are already
available. Run these commands from the repository root, one platform at a time.

```sh
for arch in arm64 amd64; do
  docker build --platform "linux/$arch" --target release-base \
    --build-arg "TOOLCHAIN_DEPS=textus-toolchain:p101-$arch-frozen-kroki-20261215" \
    -f docker/textus-toolchain/Dockerfile.base \
    -t "textus-toolchain:base-2026.12.23-$arch" docker/textus-toolchain || exit 1
done
docker image inspect --format '{{.Os}}/{{.Architecture}} {{.Id}}' \
  textus-toolchain:base-2026.12.23-arm64 textus-toolchain:base-2026.12.23-amd64
```

The dependency-image recipe and lockfiles are in the P1-01 commit `a2448f7`.
The ARM64 dependency image ID starts with `0293740b1358` and the AMD64 ID
starts with `8fcf46292177`. On another build host, load those fixed dependency
images or build them from that commit's `docker/textus-toolchain/` context.
The base pins Flutter 3.50.4 and its upstream Git revision. When updating the
SDK, update the pin and use a new base tag. The Takumi SalesOrder recipe at
`docker/takumi/salesorder/Dockerfile` defaults to the published base and takes a
separately selected `TEXTUS_PAYLOAD_IMAGE`.

For local Android APK builds, prepare a Linux x86-64 Android SDK directory with
API 36, Build Tools 36.0.0, NDK 28.2.13676358, platform-tools, and Command-Line
Tools 19.0 using Google's SDK package manager and your accepted licenses. Pass
the SDK directory as a named build context to add it to the published base:

```sh
docker build --platform linux/amd64 --target android-local \
  --build-arg ANDROID_BASE_IMAGE=ghcr.io/asami/textus-toolchain:base-2026.12.23 \
  --build-context "android-sdk=$ANDROID_SDK_LINUX_AMD64" \
  -f docker/textus-toolchain/Dockerfile.base \
  -t textus-toolchain:base-2026.12.23-android-amd64-local docker/textus-toolchain
```

Keep the SDK-enabled tag local under the [Android SDK license terms](https://developer.android.com/studio/terms).
Run `flutter build apk --debug` from the mounted Flutter app directory to write
`build/app/outputs/flutter-apk/app-debug.apk` into the mounted folder.

## Image with Cozy and CNCF

The reusable base supplies the common tools and SDKs. The separate
`Dockerfile.release` builds on the same pinned base and adds the public
Cozy 0.3.7 and CNCF 0.5.10 runtimes. It resolves each runtime into its own
classpath during the build and checks the SHA-256 of both runtime JARs.
Both commands use their bundled dependencies at startup.

Build the two Linux variants from the repository root:

```sh
for arch in arm64 amd64; do
  docker build --platform "linux/$arch" \
    -f docker/textus-toolchain/Dockerfile.release \
    -t "textus-toolchain:0.2.3-SNAPSHOT-$arch" docker/textus-toolchain || exit 1
done
```

Verify each variant's installed commands with `docker run --rm --network none
IMAGE cozy --help` and `docker run --rm --network none IMAGE cncf --help`.
Run the consumer checks against the image before assigning its release tag.
For Sanpomap print PDF, configure the Toolchain Runner image selection
(`textus.toolchain-runner.docker.image`) and allow the same image reference
in the CNCF host's [managed PDF program](../../docs/spec/managed-pdf-execution.md#host-program-and-grant).
Sanpomap calls `convertSvgPagesToPdf` through Toolchain Runner. For the local
snapshot, use `textus-toolchain:0.2.3-SNAPSHOT-arm64` on an ARM64 Docker
installation or `textus-toolchain:0.2.3-SNAPSHOT-amd64` on an x86-64 Docker
installation. After formal publication, use the common GHCR release tag for
both platforms.

## Documentation and media image

```bash
docker build \
  -t ghcr.io/asami/textus-toolchain:0.2.1-SNAPSHOT \
  docker/textus-toolchain

docker run --rm ghcr.io/asami/textus-toolchain:0.2.1-SNAPSHOT textus-toolchain check all
```

Build:

```bash
docker build \
  -t ghcr.io/asami/textus-toolchain:2026.07.06 \
  -t ghcr.io/asami/textus-toolchain:latest \
  docker/textus-toolchain
```

Validate the installed dependency sets:

```bash
docker run --rm ghcr.io/asami/textus-toolchain:2026.07.06 textus-toolchain check all
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check all
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check kroki
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check bok
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check pdf
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check video
docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check tts
```

The video check requires the Remotion CLI and verifies that `remotion`,
`@remotion/cli`, and `@remotion/renderer` use one compatible version.
Docker build arguments pin the Antora, Asciidoctor Kroki, Playwright, and
Remotion npm dependency families so rebuilding the image does not silently
change its runtime contract.

Release:

```bash
docker login ghcr.io
docker push ghcr.io/asami/textus-toolchain:2026.07.06
docker push ghcr.io/asami/textus-toolchain:latest
```

Verify the pushed image:

```bash
docker pull ghcr.io/asami/textus-toolchain:2026.07.06
docker run --rm ghcr.io/asami/textus-toolchain:2026.07.06 textus-toolchain check all
docker image inspect ghcr.io/asami/textus-toolchain:2026.07.06
```

Current release:

```text
tag: ghcr.io/asami/textus-toolchain:2026.07.06
latest: ghcr.io/asami/textus-toolchain:latest
digest: sha256:7d91af5ae740e2cf818da07a2c497e4d3f6768b5445b811a35e530f978de5183
```

The image is based on the SmartDox `smartdox-pdf` dependency image line and keeps its Kroki command/server behavior:

```bash
docker run --rm -p 9609:8000 ghcr.io/asami/textus-toolchain:latest kroki-server
```

When Cozy runs Antora through this image, the wrapper starts the bundled Kroki
server inside the container and serves it on `localhost:9609`, matching the
SmartDox Antora playbook compatibility setting. Direct SmartDox usage can still
use the existing `simplemodeling/smartdox-pdf:latest` Docker image or an
explicit Kroki server.

The wrapper passes through unknown commands, so tools remain directly runnable:

```bash
docker run --rm ghcr.io/asami/textus-toolchain:latest antora --version
docker run --rm ghcr.io/asami/textus-toolchain:latest ffmpeg -version
docker run --rm ghcr.io/asami/textus-toolchain:latest python3 -c 'import PIL; print(PIL.__version__)'
```

For direct image users, the wrapper exposes the image-level `svg-pages-to-pdf`
command used by Textus toolchain integrations:

```bash
docker run --rm -v "$PWD:/work" -w /work \
  ghcr.io/asami/textus-toolchain:latest \
  svg-pages-to-pdf --out print.pdf page-001.svg page-002.svg
```

The image also exposes the low-level Playwright command used by
`textus-toolchain-runner`. CNCF callers should prefer ToolchainRunner SPI or
Textus Scraper. Direct use is intended for deterministic CI and diagnosis:

```json
{
  "url": "https://example.org/application",
  "waitUntil": "networkidle",
  "waitForSelector": "#application",
  "timeoutSeconds": 30,
  "userAgent": "MuseumBrowser/1.0",
  "browserProfile": "standard"
}
```

```bash
docker run --rm -v "$PWD:/work" -w /work \
  ghcr.io/asami/textus-toolchain:latest \
  render-web-page --request request.json --response response.json
```

The response file contains requested/final URL, status, title, rendered HTML,
timestamp, engine, and browser. Diagnostics go to stderr. The command emits no
rendered HTML on stdout.

The request may include `userAgent`, which the standard profile applies
literally. A reviewed source may explicitly select
`browserProfile: reviewed_site_compatibility`; only that profile aligns Chromium
client hints and reduces automation disclosure without exposing raw headers or
launch arguments to the application component.

VOICEVOX Engine is not included. Cozy checks and uses VOICEVOX as an external HTTP service.

Portable English narration is provided by Piper `1.4.2`. The image contains
the `en_US-ljspeech-medium` model (public-domain source dataset) and
`en_US-joe-medium` model (CC0 source dataset). Runtime and model downloads are
pinned and SHA-256 verified during the image build. The same checks run through
`textus-toolchain check tts`; provenance and license references are available
at `/opt/textus/models/piper/manifest.json`.

Generate canonical 24 kHz mono PCM16 WAV without runtime network access:

```bash
printf '%s\n' 'Portable narration.' > narration.txt
docker run --rm --network=none -v "$PWD:/work" -w /work \
  ghcr.io/asami/textus-toolchain:0.2.1-SNAPSHOT \
  textus-toolchain piper-synthesize \
  --model en_US-ljspeech-medium \
  --input narration.txt \
  --output narration.wav
```

`scripts/check-piper-tts.sh` builds only the snapshot tag and performs this
offline smoke for both bundled models. Do not publish that tag as a validated
release image.

The v1 image includes whisper.cpp and the standard model at:

```text
/opt/textus/models/ggml-base.bin
```
