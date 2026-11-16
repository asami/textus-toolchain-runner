/*
 * @since   Jul.  2, 2026
 *  version Jul. 26, 2026
 * @version Nov. 16, 2026
 * @author  ASAMI, Tomoharu
 */
package org.simplemodeling.textus.toolchainrunner.impl

import java.nio.file.{Files, Paths}
import cats.syntax.all.*
import org.goldenport.cncf.action.{ActionCall, ActionCallShellCommandPart}
import org.goldenport.cncf.component.{Component, ComponentCreate, ComponentId}
import org.goldenport.cncf.unitofwork.ExecUowM
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.process.ShellCommand
import org.goldenport.record.Record
import org.simplemodeling.textus.toolchainrunner.ToolchainRunnerComponent

final class ComponentFactory extends ToolchainRunnerParticipantFactoryBase with Component.PrimaryComponentFactory {
  override protected def create_Component(params: ComponentCreate): Component =
    ToolchainRunnerPrimaryFactory.configureSpi(new ToolchainRunnerPrimaryComponent())

  override protected def create_Core(
    params: ComponentCreate,
    comp: Component
  ): Component.Core =
    component_core(ToolchainRunnerComponent.name, ToolchainRunnerComponent.componentId)
}

abstract class ToolchainRunnerParticipantFactoryBase extends ToolchainRunnerComponent.Factory {
  protected final val shared_services =
    Vector(
      ToolchainRunnerComponent.ToolchainService
    )

  protected final def component_core(
    name: String,
    componentid: ComponentId
  ): Component.Core =
    spec_create(name, componentid, shared_services)

  override val Toolchain: ToolchainRunnerComponent.ToolchainServiceFactory =
    DefaultToolchainServiceFactory()
}

final class ToolchainRunnerPrimaryComponent extends ToolchainRunnerComponent

object ToolchainRunnerPrimaryFactory extends ToolchainRunnerParticipantFactoryBase with Component.PrimaryComponentFactory {
  private[impl] def configureSpi(
    component: ToolchainRunnerPrimaryComponent
  ): Component =
    component.withPort(
      Component.Port
        .of(new TextusToolchainRunnerProvider(component))
        .orElse(component.port)
    )

  override protected def create_Component(params: ComponentCreate): Component =
    configureSpi(new ToolchainRunnerPrimaryComponent())

  override protected def create_Core(
    params: ComponentCreate,
    comp: Component
  ): Component.Core =
    component_core(ToolchainRunnerComponent.name, ToolchainRunnerComponent.componentId)
}

final class DefaultToolchainServiceFactory extends ToolchainRunnerComponent.ToolchainServiceFactory {
  import ToolchainRunnerComponent.ToolchainService.*

  import ManagedPdfConversion.{Failure, Result}

  override def createConvertSvgToPdfActionCall(
    core: ActionCall.Core,
    action: ConvertSvgToPdfQuery
  ): ConvertSvgToPdfActionCall =
    new ConvertSvgToPdfActionCallImpl(core, action)

  override def createConvertSvgPagesToPdfActionCall(
    core: ActionCall.Core,
    action: ConvertSvgPagesToPdfQuery
  ): ConvertSvgPagesToPdfActionCall =
    new ConvertSvgPagesToPdfActionCallImpl(core, action)

  override def createRenderWebPageActionCall(
    core: ActionCall.Core,
    action: RenderWebPageQuery
  ): RenderWebPageActionCall =
    new RenderWebPageActionCallImpl(core, action)

  private final class ConvertSvgToPdfActionCallImpl(
    val core: ActionCall.Core,
    override val action: ConvertSvgToPdfQuery
  ) extends ConvertSvgToPdfActionCall {
    protected def build_Program: ExecUowM[OperationResponse] = {
      val svg = action.record.getString("svg").getOrElse("")
      val out = action.record.getString("out").filter(_.nonEmpty).
        getOrElse(_default_pdf_out(svg, "output.pdf"))
      val dockerimage = _docker_image(action.record.getString("dockerImage"), config_string)
      ManagedPdfConversion.prepare(Vector(svg), out, dockerimage,
        action.record.getString("dockerCommand"), action.record.getString("workDir")) match {
        case Left(failure) => exec_pure(_to_response(Left(failure), out))
        case Right(prepared) =>
          process_exec(prepared.request).map { result =>
            _to_response(ManagedPdfConversion.complete(prepared, result), out)
          }
      }
    }
  }

  private final class ConvertSvgPagesToPdfActionCallImpl(
    val core: ActionCall.Core,
    override val action: ConvertSvgPagesToPdfQuery
  ) extends ConvertSvgPagesToPdfActionCall {
    protected def build_Program: ExecUowM[OperationResponse] = {
      val svgfiles = _split_svg_files(action.record.getString("svgFiles").getOrElse(""))
      val out = action.record.getString("out").filter(_.nonEmpty).getOrElse("print.pdf")
      val dockerimage = _docker_image(action.record.getString("dockerImage"), config_string)
      ManagedPdfConversion.prepare(svgfiles, out, dockerimage,
        action.record.getString("dockerCommand"), action.record.getString("workDir")) match {
        case Left(failure) => exec_pure(_to_response(Left(failure), out))
        case Right(prepared) =>
          process_exec(prepared.request).map { result =>
            _to_response(ManagedPdfConversion.complete(prepared, result), out)
          }
      }
    }
  }

  private final class RenderWebPageActionCallImpl(
    val core: ActionCall.Core,
    override val action: RenderWebPageQuery
  ) extends RenderWebPageActionCall with ActionCallShellCommandPart {
    protected def build_Program: ExecUowM[OperationResponse] = {
      val request = PlaywrightRenderRequest(
        action.record.getString("url").getOrElse(""),
        action.record.getString("waitUntil").filter(_.nonEmpty),
        action.record.getString("waitForSelector").filter(_.nonEmpty),
        action.record.getInt("timeoutSeconds"),
        action.record.getString("userAgent").filter(_.nonEmpty),
        action.record.getString("browserProfile").filter(_.nonEmpty)
      )
      val dockerimage = _docker_image(action.record.getString("dockerImage"), config_string)
      val dockercommand = action.record.getString("dockerCommand").filter(_.nonEmpty).getOrElse("docker")
      val configuredwork = action.record.getString("workDir").filter(_.nonEmpty).map(Paths.get(_))
      val work = configuredwork.getOrElse(Files.createTempDirectory("textus-toolchain-render-"))
      PlaywrightRenderLogic.prepare(request, dockerimage, dockercommand, work) match {
        case Left(message) =>
          exec_from(org.goldenport.Consequence.resourceInvalid(message))
        case Right(prepared) =>
          shell_exec(ShellCommand(prepared.command, Some(prepared.work))).flatMap { result =>
            val response =
              if (result.exitCode != 0)
                org.goldenport.Consequence.serviceUnavailable(s"Playwright render command failed with exit ${result.exitCode}")
              else
                PlaywrightRenderLogic.parseResponse(prepared.responseFile) match {
                  case Right(value) => org.goldenport.Consequence.success(_render_response(value))
                  case Left(message) => org.goldenport.Consequence.operationInvalid(message)
                }
            PlaywrightRenderLogic.cleanup(prepared, configuredwork.isEmpty)
            exec_from(response)
          }
      }
    }
  }

  private def _split_svg_files(value: String): Vector[String] =
    value.split("[\n,]").toVector.map(_.trim).filter(_.nonEmpty)

  private def _default_pdf_out(svg: String, fallback: String): String = {
    val trimmed = svg.trim
    if (trimmed.isEmpty)
      fallback
    else {
      val separator = math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'))
      val name = trimmed.substring(separator + 1)
      val stem = if (name.toLowerCase.endsWith(".svg")) name.substring(0, name.length - 4) else name
      trimmed.substring(0, separator + 1) + stem + ".pdf"
    }
  }

  private def _docker_image(
    explicit: Option[String],
    config: String => Option[String]
  ): String =
    explicit.filter(_.nonEmpty).
      orElse(_docker_image_config(config)).
      orElse(sys.env.get("TEXTUS_TOOLCHAIN_DOCKER_IMAGE").filter(_.nonEmpty)).
      orElse(sys.env.get("COZY_DOCKER_IMAGE").filter(_.nonEmpty)).
      getOrElse("ghcr.io/asami/textus-toolchain:latest")

  private def _docker_image_config(config: String => Option[String]): Option[String] =
    Vector(
      "textus.toolchain-runner.docker.image",
      "textus.toolchainRunner.docker.image",
      "textus.toolchain.docker.image",
      "cozy.toolchain.docker.image",
      "cozy.docker-image",
      "cozy.docker.image"
    ).flatMap(config).map(_.trim).find(_.nonEmpty)

  private def _to_response(result: Either[Failure, Result], out: String): OperationResponse =
    result match {
      case Right(value) =>
        OperationResponse.RecordResponse(Record.data(
          "valid" -> true,
          "errorCount" -> 0,
          "warningCount" -> 0,
          "message" -> s"created PDF: ${value.out.toString}",
          "out" -> value.out.toString,
          "pageCount" -> value.pagecount,
          "dockerImage" -> value.dockerimage
        ))
      case Left(failure) =>
        OperationResponse.RecordResponse(Record.data(
          "valid" -> false,
          "errorCount" -> 1,
          "warningCount" -> 0,
          "message" -> failure.message,
          "failureKind" -> failure.kind,
          "out" -> out,
          "pageCount" -> 0,
          "dockerImage" -> ""
        ))
    }

  private def _render_response(response: PlaywrightRenderResponse): OperationResponse =
    OperationResponse.RecordResponse(Record.data(
      "requestedUrl" -> response.requestedUrl,
      "finalUrl" -> response.finalUrl,
      "status" -> response.status,
      "title" -> response.title,
      "html" -> response.html,
      "renderedAt" -> response.renderedAt,
      "engine" -> response.engine,
      "browser" -> response.browser
    ))
}

object DefaultToolchainServiceFactory {
  def apply(): DefaultToolchainServiceFactory = new DefaultToolchainServiceFactory()
}
