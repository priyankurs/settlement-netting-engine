package posttrade.settlement

import posttrade.settlement.domain.AffirmedTrade
import posttrade.settlement.io.Csv

import java.nio.file.{Files, Paths}
import scala.jdk.CollectionConverters.*

/** Loads sample-data/affirmed-trades.csv so the README numbers are checked by the build. */
object SampleTrades:
  lazy val all: List[AffirmedTrade] =
    Files
      .readAllLines(Paths.get("sample-data", "affirmed-trades.csv"))
      .asScala
      .toList
      .drop(1)
      .filter(_.trim.nonEmpty)
      .map(line => Csv.parseTrade(line).fold(err => throw new IllegalStateException(err), identity))
