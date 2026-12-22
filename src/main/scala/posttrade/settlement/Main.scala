package posttrade.settlement

import cats.effect.{ExitCode, IO, IOApp}
import fs2.Stream
import fs2.io.file.{Files, Path}
import posttrade.settlement.instruction.{Mt54xRenderer, SsiRepository}
import posttrade.settlement.io.Csv

/** End-of-day settlement run: affirmed trades + SSIs in, netted MT541/MT543 instructions and an exception list out.
  *
  * {{{
  * sbt "run sample-data/affirmed-trades.csv sample-data/ssi.csv target/settlement"
  * }}}
  */
object Main extends IOApp:

  def run(args: List[String]): IO[ExitCode] =
    val tradesPath = Path(args.lift(0).getOrElse("sample-data/affirmed-trades.csv"))
    val ssiPath    = Path(args.lift(1).getOrElse("sample-data/ssi.csv"))
    val outDir     = Path(args.lift(2).getOrElse("target/settlement"))

    for
      trades <- readCsv(tradesPath, Csv.parseTrade)
      ssis   <- readCsv(ssiPath, Csv.parseSsi)
      result  = SettlementRun.run(trades, SsiRepository(ssis))
      _      <- Files[IO].createDirectories(outDir)
      _      <- write(outDir / "instructions.txt", result.instructions.map(i => s"{${i.messageType}}\n${Mt54xRenderer.render(i)}\n-}"))
      _      <- write(outDir / "summary.csv", Csv.SummaryHeader :: Csv.summaryLines(result))
      _      <- report(result)
    yield if result.exceptions.isEmpty then ExitCode.Success else ExitCode(2)

  private def report(r: RunResult): IO[Unit] =
    val lines =
      List(
        s"Trades in:            ${r.tradeCount}",
        s"Instructions out:     ${r.instructions.size}  (${r.instructions.count(_.messageType == "MT541")} MT541, ${r.instructions.count(_.messageType == "MT543")} MT543)",
        s"Fully offset:         ${r.offsets.size} position(s), trades ${r.offsets.flatMap(_.tradeRefs).mkString(", ")}",
        s"Instructions saved:   ${r.instructionsSaved} by netting",
        s"Exceptions:           ${r.exceptions.size}"
      ) ++ r.exceptions.map(e => s"  ! ${e.position.tradeRefs.mkString("|")}: ${e.reason}")
    IO.println(lines.mkString("\n"))

  private def readCsv[A](path: Path, parse: String => Either[String, A]): IO[List[A]] =
    Files[IO]
      .readUtf8Lines(path)
      .drop(1)
      .filter(_.trim.nonEmpty)
      .zipWithIndex
      .evalMap { case (line, i) =>
        IO.fromEither(parse(line).left.map(err => new IllegalArgumentException(s"$path line ${i + 2}: $err")))
      }
      .compile
      .toList

  private def write(path: Path, lines: List[String]): IO[Unit] =
    Stream
      .emits(lines)
      .intersperse("\n")
      .through(fs2.text.utf8.encode)
      .through(Files[IO].writeAll(path))
      .compile
      .drain
