package org.simplemodeling.textus.toolchainrunner.impl

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import scala.util.Try
import org.goldenport.cncf.processexecution.*

/** Component-side request and result contract; execution authority belongs to the host.
 * @since   Nov. 16, 2026
 * @version Nov. 16, 2026
 */
private[toolchainrunner] object ManagedPdfConversion {
  final case class Failure(kind: String, message: String)
  final case class Result(out: Path, pagecount: Int, dockerimage: String)
  final case class Prepared(request: ProcessExecutionRequest, out: Path, pagecount: Int, dockerimage: String)

  val capability: ProcessCapabilityId = ProcessCapabilityId.parseC("toolchain-svg-pages-to-pdf").TAKE
  private val _input_limit = 16 * 1024 * 1024
  private val _total_limit = 64L * 1024 * 1024
  private val _pdf_header = "%PDF-".getBytes(StandardCharsets.US_ASCII).toVector

  def prepare(
    svgFiles: Vector[String],
    out: String,
    dockerImage: String,
    dockerCommand: Option[String],
    workDir: Option[String]
  ): Either[Failure, Prepared] = {
    if (dockerCommand.exists(_ != "docker"))
      Left(_invalid("dockerCommand must be absent or literal docker; the runtime selects the executable"))
    else if (workDir.exists(_.nonEmpty))
      Left(_invalid("workDir overrides are unavailable; the runtime owns the WorkArea"))
    else if (svgFiles.isEmpty || svgFiles.size > 16 || svgFiles.exists(_.trim.isEmpty))
      Left(_invalid("svgFiles must contain between one and sixteen SVG files"))
    else if (dockerImage.isEmpty || dockerImage.exists(_.isControl))
      Left(_invalid("dockerImage must be a nonempty image identity without control characters"))
    else {
      val output = Try(Paths.get(out).toAbsolutePath.normalize).toEither.left.map(_ => _invalid("Invalid output path"))
      val inputs = svgFiles.zipWithIndex.foldLeft[Either[Failure, Vector[ProcessExecutionInputFile]]](Right(Vector.empty)) {
        case (acc, (file, index)) => acc.flatMap { files =>
          _read_input(file).flatMap { bytes =>
            if (files.foldLeft(0L)((sum, input) => sum + input.content.length) + bytes.length > _total_limit)
              Left(_invalid("SVG inputs exceed the 64 MiB aggregate limit"))
            else {
              val name = f"page-${index + 1}%03d"
              val input = ProcessExecutionInputFile.createC(
                ProcessArtifactName.parseC(name).TAKE,
                WorkAreaRelativePath.parseC(name + ".svg").TAKE,
                bytes, _input_limit.toLong
              ).TAKE
              Right(files :+ input)
            }
          }
        }
      }
      for {
        outputpath <- output
        files <- inputs
      } yield Prepared(
        ProcessExecutionRequest(
          capability,
          arguments = Vector(dockerImage, "svg-pages-to-pdf", "--out", "/dev/stdout") ++ files.map(_.path.value),
          inputFiles = files
        ), outputpath, files.size, dockerImage
      )
    }
  }

  def complete(prepared: Prepared, result: ProcessExecutionResult): Either[Failure, Result] = {
    val checked = result.termination match {
      case ProcessExecutionTermination.Exited(0) =>
        if (result.stdout.truncated || result.stderr.truncated)
          Left(_failed("PDF process capture was truncated"))
        else if (result.stdout.byteCount > _total_limit || result.stdout.content.length.toLong > _total_limit ||
          result.stdout.byteCount != result.stdout.content.length.toLong)
          Left(_failed("PDF process stdout exceeded or violated the 64 MiB capture bound"))
        else if (!result.stdout.content.startsWith(_pdf_header))
          Left(_failed("PDF process stdout is empty or lacks the PDF header"))
        else Right(result.stdout.content)
      case ProcessExecutionTermination.Exited(code) => Left(_failed(s"PDF process failed with exit $code"))
      case ProcessExecutionTermination.NotStarted => Left(_failed("PDF process was not started"))
      case ProcessExecutionTermination.LaunchFailed => Left(_failed("PDF process launch failed"))
      case ProcessExecutionTermination.TimedOut => Left(_failed("PDF process timed out"))
      case ProcessExecutionTermination.Cancelled => Left(_failed("PDF process was cancelled"))
      case ProcessExecutionTermination.TerminationUnconfirmed => Left(_failed("PDF process termination was not confirmed"))
      case ProcessExecutionTermination.OutputLimitExceeded(_) => Left(_failed("PDF process output limit exceeded"))
      case ProcessExecutionTermination.ArtifactLimitExceeded => Left(_failed("PDF process artifact limit exceeded"))
    }
    checked.flatMap { bytes =>
      Try {
        Option(prepared.out.getParent).foreach(Files.createDirectories(_))
        Files.write(prepared.out, bytes.toArray)
        Result(prepared.out, prepared.pagecount, prepared.dockerimage)
      }.toEither.left.map(_ => _failed("Unable to write the requested PDF output"))
    }
  }

  private def _read_input(file: String): Either[Failure, Vector[Byte]] =
    Try(Paths.get(file)).toEither.left.map(_ => _invalid("Invalid SVG input path")).flatMap { path =>
      if (!Files.isRegularFile(path) || !Files.isReadable(path))
        Left(_invalid("SVG file not found or unreadable"))
      else Try {
        val input = Files.newInputStream(path)
        try input.readNBytes(_input_limit + 1)
        finally input.close()
      }.toEither.left.map(_ => _invalid("SVG file is unreadable")).flatMap { bytes =>
        if (bytes.isEmpty || bytes.length > _input_limit)
          Left(_invalid("SVG input must be nonempty and at most 16 MiB"))
        else Right(bytes.toVector)
      }
    }

  private def _invalid(message: String): Failure = Failure("invalid-input", message)
  private def _failed(message: String): Failure = Failure("execution-failed", message)
}
