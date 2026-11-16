/*
 * @since   Jul.  2, 2026
 *  version Aug.  6, 2026
 * @version Nov. 16, 2026
 * @author  ASAMI, Tomoharu
 */
package org.simplemodeling.textus.toolchainrunner

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Paths}
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import org.goldenport.Consequence
import org.goldenport.cncf.component.{ComponentCreate, ComponentOrigin}
import org.goldenport.cncf.config.RuntimeConfig
import org.goldenport.cncf.context.GlobalContext
import org.goldenport.cncf.workarea.WorkAreaSpace
import org.goldenport.cncf.context.{ExecutionContext, ScopeContext, ScopeKind}
import org.goldenport.cncf.processexecution.*
import org.goldenport.cncf.spi.{SpiContract, SpiSelection}
import org.goldenport.cncf.spi.toolchain.runner.{ConvertSvgPagesToPdfRequest, ToolchainRunner}
import org.goldenport.cncf.subsystem.Subsystem
import org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture
import org.goldenport.configuration.{Configuration, ConfigurationTrace, ResolvedConfiguration}
import org.goldenport.protocol.{Property, Request}
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.toolchainrunner.impl

class ComponentFactorySpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _capability = impl.ManagedPdfConversion.capability
  private val _image = "fake/textus-toolchain:latest"
  private val _pdf = "%PDF-1.7\nmanaged fake PDF\n".getBytes(StandardCharsets.US_ASCII).toVector

  "ToolchainRunner component" should {
    "publish a ToolchainRunner SPI that inherits managed process admission" in {
      Given("a component with a parent runtime scope, an admitted image and a deterministic PDF result")
      val profile = _profile()
      val component = _component_under_test(profile)
      given ExecutionContext = component.logic.executionContext()
      val dir = Files.createTempDirectory("toolchain-managed-spi")
      val svg = dir.resolve("main.svg")
      val out = dir.resolve("print.pdf")
      val content = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>"
      Files.writeString(svg, content)
      val provider = component.port.entries.collectFirst {
        case value: impl.TextusToolchainRunnerProvider => value
      }.get
      val spi = provider.provide(SpiContract("toolchain-runner", classOf[ToolchainRunner]), SpiSelection()).TAKE

      When("the provider converts one SVG through the actual operation")
      val response = spi.convertSvgPagesToPdf(ConvertSvgPagesToPdfRequest(
        svgFiles = Vector(svg.toString), out = Some(out.toString),
        dockerCommand = Some("docker"), dockerImage = Some(_image)
      )).TAKE

      Then("the SPI returns the managed artifact and the driver sees bounded relative input")
      response.valid shouldBe true
      response.pageCount shouldBe 1
      response.out shouldBe Some(out.toAbsolutePath.normalize.toString)
      response.dockerImage shouldBe Some(_image)
      Files.readAllBytes(out).toVector shouldBe _pdf
      val request = profile.driver.executions.map(_.request).head
      request.capability shouldBe _capability
      request.arguments shouldBe Vector(_image, "svg-pages-to-pdf", "--out", "/dev/stdout", "page-001.svg")
      request.workingDirectory shouldBe None
      request.outputs shouldBe empty
      request.inputFiles.map(_.name.value) shouldBe Vector("page-001")
      request.inputFiles.map(_.path.value) shouldBe Vector("page-001.svg")
      request.inputFiles.head.content shouldBe content.getBytes(StandardCharsets.UTF_8).toVector
      request.inputFiles.head.maximumBytes shouldBe 16L * 1024 * 1024
      component.scopeContext shouldBe a [org.goldenport.cncf.component.Component.Context]
      component.scopeContext.parent.get.processExecutionAdmissionOption should not be empty
    }

    Vector(1, 2, 16).foreach { count =>
      s"convert $count ordered pages through the managed UoW" in {
        Given("distinct ordered SVG inputs and a host-authorized deterministic conversion")
        val profile = _profile()
        val component = _component_under_test(profile)
        given ExecutionContext = component.logic.executionContext()
        val dir = Files.createTempDirectory("toolchain-managed-pages")
        val inputs = Vector.tabulate(count) { index =>
          val path = dir.resolve(s"source-$index.svg")
          Files.writeString(path, s"<svg><title>$index</title></svg>")
          path
        }
        val out = dir.resolve("print.pdf")
        val operation = if (count == 1) "convertSvgToPdf" else "convertSvgPagesToPdf"
        val inputkey = if (count == 1) "svg" else "svgFiles"

        When("the public PDF operation interprets the request")
        val record = _operation_record(component, operation,
          inputkey -> inputs.mkString(","), "out" -> out.toString, "dockerImage" -> _image)

        Then("the result preserves page count and the request preserves input order and bytes")
        record.getBoolean("valid") shouldBe Some(true)
        record.getInt("pageCount") shouldBe Some(count)
        record.getString("out") shouldBe Some(out.toAbsolutePath.normalize.toString)
        record.getString("dockerImage") shouldBe Some(_image)
        Files.readAllBytes(out).toVector shouldBe _pdf
        profile.driver.executions.size shouldBe 1
        val request = profile.driver.executions.head.request
        val names = Vector.tabulate(count)(index => f"page-${index + 1}%03d.svg")
        request.arguments shouldBe Vector(_image, "svg-pages-to-pdf", "--out", "/dev/stdout") ++ names
        request.inputFiles.map(_.path.value) shouldBe names
        request.inputFiles.map(_.content) shouldBe inputs.map(path => Files.readAllBytes(path).toVector)
      }
    }

    Vector("missing", "directory", "empty", "too-many", "oversize", "docker-path", "docker-empty", "workdir", "nul-path").foreach { mode =>
      s"refuse $mode input before managed process launch" in {
        Given("a managed component and a request outside the PDF input contract")
        val profile = _profile()
        val component = _component_under_test(profile)
        given ExecutionContext = component.logic.executionContext()
        val dir = Files.createTempDirectory("toolchain-managed-invalid")
        val svg = dir.resolve("page.svg")
        Files.writeString(svg, "<svg/>")
        val out = dir.resolve("print.pdf")
        Files.writeString(out, "existing output")
        if (mode == "oversize") {
          val channel = FileChannel.open(svg, StandardOpenOption.WRITE)
          try {
            channel.position(16L * 1024 * 1024)
            channel.write(java.nio.ByteBuffer.wrap(Array[Byte](0)))
          } finally channel.close()
        }
        val files = mode match {
          case "missing" => dir.resolve("missing.svg").toString
          case "directory" => dir.toString
          case "empty" => ""
          case "too-many" => Vector.fill(17)(svg.toString).mkString(",")
          case "nul-path" => "bad\u0000.svg"
          case _ => svg.toString
        }
        val overrides = mode match {
          case "docker-path" => Vector("dockerCommand" -> "/tmp/caller-docker")
          case "docker-empty" => Vector("dockerCommand" -> "")
          case "workdir" => Vector("workDir" -> dir.toString)
          case _ => Vector.empty
        }

        When("the invalid conversion request is interpreted")
        val record = _operation_record(component, "convertSvgPagesToPdf",
          (Vector("svgFiles" -> files, "out" -> out.toString, "dockerImage" -> _image) ++ overrides)*)

        Then("the operation reports invalid input and preserves the existing output")
        record.getBoolean("valid") shouldBe Some(false)
        record.getString("failureKind") shouldBe Some("invalid-input")
        profile.driver.executions shouldBe empty
        Files.readString(out) shouldBe "existing output"
      }
    }

    "accept a complete six MiB map PDF under the finite stdout allowance" in {
      Given("a host-authorized map conversion with a complete PDF capture larger than six MiB")
      val bytes = _pdf ++ Vector.fill[Byte](6 * 1024 * 1024)(32.toByte)
      val result = _result().copy(stdout = ProcessExecutionCapture(bytes, bytes.length.toLong, false))
      val profile = _profile(result)
      val component = _component_under_test(profile)
      given ExecutionContext = component.logic.executionContext()
      val dir = Files.createTempDirectory("toolchain-managed-map-size")
      val svg = dir.resolve("map.svg")
      val out = dir.resolve("map.pdf")
      Files.writeString(svg, "<svg/>")

      When("the actual PDF action validates the bounded map capture")
      val record = _operation_record(component, "convertSvgToPdf",
        "svg" -> svg.toString, "out" -> out.toString, "dockerImage" -> _image)

      Then("the finite host limit admits the full map artifact")
      record.getBoolean("valid") shouldBe Some(true)
      Files.size(out) shouldBe bytes.length.toLong
      profile.driver.executions.head.effectiveLimits.stdoutBytes shouldBe Some(64L * 1024 * 1024)
    }

    "preserve invalid-input classification through the ToolchainRunner SPI" in {
      Given("a managed SPI provider and a missing SVG input")
      val profile = _profile()
      val component = _component_under_test(profile)
      given ExecutionContext = component.logic.executionContext()
      val dir = Files.createTempDirectory("toolchain-managed-spi-invalid")
      val provider = component.port.entries.collectFirst {
        case value: impl.TextusToolchainRunnerProvider => value
      }.get
      val spi = provider.provide(SpiContract("toolchain-runner", classOf[ToolchainRunner]), SpiSelection()).TAKE

      When("the SPI receives an unavailable input")
      val response = spi.convertSvgPagesToPdf(ConvertSvgPagesToPdfRequest(
        svgFiles = Vector(dir.resolve("missing.svg").toString), out = Some(dir.resolve("out.pdf").toString)
      )).TAKE

      Then("the provider preserves the operation failure without invoking a process")
      response.valid shouldBe false
      response.metadata.get("failureKind") shouldBe Some("invalid-input")
      profile.driver.executions shouldBe empty
    }

    Vector("unconfigured", "unknown", "no-grant", "image-denied").foreach { mode =>
      s"preserve a structured $mode admission refusal without fallback" in {
        Given("valid SVG input and a runtime that does not authorize the requested conversion")
        val profile = _profile()
        val component = _component_under_test(profile, mode)
        given ExecutionContext = component.logic.executionContext()
        val dir = Files.createTempDirectory("toolchain-managed-denied")
        val svg = dir.resolve("page.svg")
        val out = dir.resolve("print.pdf")
        Files.writeString(svg, "<svg/>")
        Files.writeString(out, "existing output")
        val image = if (mode == "image-denied") "unapproved/image:latest" else _image

        When("the actual action requests the capability")
        val response = _operation_result(component, "convertSvgPagesToPdf",
          "svgFiles" -> svg.toString, "out" -> out.toString, "dockerImage" -> image)

        Then("admission remains a Consequence failure and no driver is invoked")
        response.isSuccess shouldBe false
        profile.driver.executions shouldBe empty
        Files.readString(out) shouldBe "existing output"
      }
    }

    Vector(
      ProcessExecutionTermination.Exited(23) -> "exit 23",
      ProcessExecutionTermination.NotStarted -> "not started",
      ProcessExecutionTermination.LaunchFailed -> "launch failed",
      ProcessExecutionTermination.TimedOut -> "timed out",
      ProcessExecutionTermination.Cancelled -> "cancelled",
      ProcessExecutionTermination.TerminationUnconfirmed -> "not confirmed",
      ProcessExecutionTermination.OutputLimitExceeded(ProcessExecutionStream.Stdout) -> "output limit",
      ProcessExecutionTermination.ArtifactLimitExceeded -> "artifact limit"
    ).foreach { case (termination, diagnostic) =>
      s"reject $termination without publishing partial output" in {
        Given("a managed process terminal outcome and an existing requested output")
        val result = _result().copy(termination = termination)
        val profile = _profile(result)
        val component = _component_under_test(profile)
        given ExecutionContext = component.logic.executionContext()
        val dir = Files.createTempDirectory("toolchain-managed-terminal")
        val svg = dir.resolve("page.svg")
        val out = dir.resolve("print.pdf")
        Files.writeString(svg, "<svg/>")
        Files.writeString(out, "existing output")

        When("the actual PDF action receives the managed terminal result")
        val record = _operation_record(component, "convertSvgPagesToPdf",
          "svgFiles" -> svg.toString, "out" -> out.toString, "dockerImage" -> _image)

        Then("the safe diagnostic identifies the outcome and leaves the output intact")
        record.getBoolean("valid") shouldBe Some(false)
        record.getString("failureKind") shouldBe Some("execution-failed")
        record.getString("message").get should include(diagnostic)
        record.getString("message").get should not include "secret stderr"
        profile.driver.executions.size shouldBe 1
        Files.readString(out) shouldBe "existing output"
      }
    }

    Vector("stdout-truncated", "stderr-truncated", "empty", "invalid-pdf", "byte-limit", "byte-count").foreach { mode =>
      s"reject $mode successful-exit payload without output overwrite" in {
        Given("an exit-zero process result with an incomplete or invalid PDF capture")
        val base = _result()
        val result = mode match {
          case "stdout-truncated" => base.copy(stdout = base.stdout.copy(truncated = true))
          case "stderr-truncated" => base.copy(stderr = base.stderr.copy(truncated = true))
          case "empty" => base.copy(stdout = ProcessExecutionCapture(Vector.empty, 0L, false))
          case "invalid-pdf" => base.copy(stdout = ProcessExecutionCapture(Vector[Byte](1, 2, 3), 3L, false))
          case "byte-limit" => base.copy(stdout = base.stdout.copy(byteCount = 64L * 1024 * 1024 + 1L))
          case _ => base.copy(stdout = base.stdout.copy(byteCount = base.stdout.byteCount + 1L))
        }
        val profile = _profile(result)
        val component = _component_under_test(profile)
        given ExecutionContext = component.logic.executionContext()
        val dir = Files.createTempDirectory("toolchain-managed-payload")
        val svg = dir.resolve("page.svg")
        val out = dir.resolve("print.pdf")
        Files.writeString(svg, "<svg/>")
        Files.writeString(out, "existing output")

        When("the actual action validates the process capture")
        val record = _operation_record(component, "convertSvgPagesToPdf",
          "svgFiles" -> svg.toString, "out" -> out.toString, "dockerImage" -> _image)

        Then("the invalid payload is an execution failure and no partial output is written")
        record.getBoolean("valid") shouldBe Some(false)
        record.getString("failureKind") shouldBe Some("execution-failed")
        Files.readString(out) shouldBe "existing output"
      }
    }

    "own the Textus toolchain Docker assets" in {
      Given("the Textus toolchain source assets")
      val root = Paths.get(sys.props("user.dir")).toAbsolutePath.normalize()

      When("the Dockerfile, wrapper, narration manifest, and component manual are inspected")
      val dockerfile = Files.readString(root.resolve("docker/textus-toolchain/Dockerfile"), StandardCharsets.UTF_8)
      val script = Files.readString(root.resolve("docker/textus-toolchain/textus-toolchain"), StandardCharsets.UTF_8)
      val pipermanifest = Files.readString(root.resolve("docker/textus-toolchain/piper-models.json"), StandardCharsets.UTF_8)
      val manual = Files.readString(root.resolve("src/main/web/docs/user-guide.html"), StandardCharsets.UTF_8)
      val manualmarkdown = Files.readString(root.resolve("src/main/web/docs/user-guide.md"), StandardCharsets.UTF_8)

      Then("the Dockerfile includes the BoK, PDF, and video runtime dependencies")
      dockerfile should include("asciidoctor-pdf")
      dockerfile should include("ARG ANTORA_VERSION=3.1.15")
      dockerfile should include("ARG ASCIIDOCTOR_KROKI_VERSION=0.18.1")
      dockerfile should include("ARG PLAYWRIGHT_VERSION=1.61.1")
      dockerfile should include("ARG REMOTION_VERSION=4.0.490")
      dockerfile should include("ARG PIPER_VERSION=1.4.2")
      dockerfile should include("ARG PIPER_VOICES_REF=5b44ec7bab7c5822cfec48fbd5aa99db71a823d6")
      dockerfile should include("PIPER_AMD64_SHA256")
      dockerfile should include("PIPER_ARM64_SHA256")
      dockerfile should include("@antora/cli")
      dockerfile should include("ffmpeg")
      dockerfile should include("playwright")
      dockerfile should include("@remotion/cli")
      dockerfile should include("@remotion/renderer")
      dockerfile should include("remotion versions")
      dockerfile should include("python3-pil")
      dockerfile should include("whisper.cpp")
      dockerfile should include("ggml-base.bin")
      dockerfile should include("piper-models.json")
      dockerfile should include("NODE_PATH")
      dockerfile should include("FROM ${KROKI_IMAGE}")

      And("the wrapper exposes deterministic toolchain checks and command pass-through")
      script should include("check_bok")
      script should include("check_pdf")
      script should include("check_kroki")
      script should include("check_video")
      script should include("check_tts")
      script should include("piper_synthesize")
      script should include("piper-synthesize")
      script should include("require_command remotion")
      script should include("require.resolve('@remotion/cli')")
      script should include("remotion versions")
      script should include("svg_pages_to_pdf")
      script should include("svg-pages-to-pdf")
      script should include("render_web_page")
      script should include("render-web-page")
      script should include("request JSON is invalid")
      script should include("browser rendering failed")
      script should include("browserContextOptions")
      script should include("reviewedCompatibilityContext")
      script should include("sec-ch-ua-platform")
      script should include("AutomationControlled")
      script should include("Usage: svg-pages-to-pdf --out output.pdf")
      script should include("SVG file not found")
      script should include("preferCSSPageSize")
      script should include("node_with_global_modules")
      script should include("npm root -g")
      script should include("fs.existsSync(path)")
      script should include("kroki-server")
      script should include("SMARTDOX_KROKI_PORT=\"${SMARTDOX_KROKI_PORT:-9609}\"")
      script should include("textus-toolchain check ${target}: ok")
      script should include("exec \"$@\"")

      And("the portable narration models have pinned provenance and permissive source terms")
      pipermanifest should include("textus.piper-models.v1")
      pipermanifest should include("en_US-ljspeech-medium")
      pipermanifest should include("public-domain")
      pipermanifest should include("en_US-joe-medium")
      pipermanifest should include("CC0-1.0")
      pipermanifest should include("modelSha256")
      pipermanifest should include("licenseSha256")

      And("the CAR manual is the component developer source for direct Docker usage")
      manual should include("Textus Toolchain Runner")
      manual should include("Textus Component Developer Guide")
      manual should include("src/main/cozy/textus-toolchain-runner.cml")
      manual should include("/man/{component}/user-guide.html")
      manual should include("/man/{component}/user-guide.md")
      manual should include("/help/{component}")
      manual should include("Direct Docker Image Usage")
      manual should include("docker run --rm ghcr.io/asami/textus-toolchain:latest textus-toolchain check all")
      manual should include("svg-pages-to-pdf --out print.pdf")
      manualmarkdown should include("# Textus Toolchain Runner Component Developer Guide")
      manualmarkdown should include("/man/{component}/user-guide.md")
    }
  }

  private def _result(): ProcessExecutionResult = {
    val stderr = "secret stderr".getBytes(StandardCharsets.UTF_8).toVector
    ProcessExecutionResult(ProcessExecutionTermination.Exited(0),
      ProcessExecutionCapture(_pdf, _pdf.length.toLong, false),
      ProcessExecutionCapture(stderr, stderr.length.toLong, false),
      Vector.empty, 1L, "managed-pdf-test")
  }

  private def _profile(result: ProcessExecutionResult = _result()): ProcessExecutionTestProfile =
    ProcessExecutionTestProfile(Map(_capability -> result))

  private def _component_under_test(
    profile: ProcessExecutionTestProfile,
    mode: String = "configured"
  ): impl.ToolchainRunnerPrimaryComponent = {
    val names = Vector.tabulate(16)(index => f"page-${index + 1}%03d")
    val prefix = Vector("run", "--rm", "--network", "none", "--mount",
      "type=bind,src=.,target=/work,readonly", "-w", "/work")
    val templates = (1 to 16).map { count =>
      ProcessArgumentTemplate((Vector(_image, "svg-pages-to-pdf", "--out", "/dev/stdout") ++
        names.take(count).map(_ + ".svg")).map(ProcessArgumentSlot.Literal.apply))
    }.toSet
    val limits = ProcessExecutionLimits(Some(1000L), Some(1000L), Some(100L),
      Some(1L), Some(64L * 1024 * 1024), Some(1024L), Some(32L), Some(4096L),
      Some(1L), Some(1L), Some(64L * 1024 * 1024))
    val inputpaths = names.map(name => ProcessArtifactName.parseC(name).TAKE ->
      WorkAreaRelativePath.parseC(name + ".svg").TAKE).toMap
    val definition = ProcessProgramDefinition.fromRuntimeC(
      _capability, "managed-pdf-test", "/test/runtime-owned-docker", prefix,
      ProcessArgumentPolicy(prefix, admission = ProcessArgumentAdmission.Template,
        permittedArgumentTemplates = templates), limits, Set.empty,
      allowedinputfiles = inputpaths.keySet, allowedinputfilepaths = inputpaths
    ).TAKE
    val policy = ProcessExecutionPolicy.createC(if (mode == "unknown") Vector.empty else Vector(definition)).TAKE
    val admission = ProcessExecutionAdmission.createC(policy,
      if (mode == "no-grant") Vector.empty else Vector(ProcessExecutionGrant(_capability))).TAKE
    GlobalContext.set(GlobalContext(WorkAreaSpace.create(RuntimeConfig.default)))
    val runtime = ScopeContext(
      kind = ScopeKind.Runtime, name = "managed-pdf-test-runtime", parent = None,
      observabilitycontext = ExecutionContext.create().observability,
      processexecutiondriveroption = Some(profile.driver),
      processexecutionadmissionoption = if (mode == "unconfigured") None else Some(admission)
    )
    val bundlefactory = new impl.ComponentFactory()
    val subsystem = RuntimeBindingAdmissionFixture.admit(new Subsystem(
      name = "toolchain-runner-spec",
      configuration = ResolvedConfiguration(Configuration.empty, ConfigurationTrace.empty)
    ))
    val bundle = bundlefactory.create(ComponentCreate(subsystem, ComponentOrigin.Main))
    subsystem.add(bundle.participants)
    val component = bundle.primary.asInstanceOf[impl.ToolchainRunnerPrimaryComponent]
    component.withScopeContext(runtime)
    component
  }

  private def _operation_result(
    component: impl.ToolchainRunnerPrimaryComponent,
    operation: String,
    properties: (String, String)*
  )(using ctx: ExecutionContext): Consequence[OperationResponse] = {
    val request = Request.of(
      component = ToolchainRunnerComponent.name, service = "Toolchain", operation = operation,
      properties = properties.map { case (key, value) => Property(key, value, None) }.toList
    )
    component.logic.makeOperationRequest(request).flatMap { action =>
      component.logic.executeAction(action.asInstanceOf[org.goldenport.cncf.action.Action], ctx)
    }
  }

  private def _operation_record(
    component: impl.ToolchainRunnerPrimaryComponent,
    operation: String,
    properties: (String, String)*
  )(using ctx: ExecutionContext): Record =
    _operation_result(component, operation, properties*).TAKE match {
      case OperationResponse.RecordResponse(record) => record
      case other => fail(s"expected record response but got $other")
    }
}
