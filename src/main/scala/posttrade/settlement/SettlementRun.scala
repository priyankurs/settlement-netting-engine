package posttrade.settlement

import posttrade.settlement.domain.{AffirmedTrade, Ssi}
import posttrade.settlement.instruction.{SettlementInstruction, SsiRepository}
import posttrade.settlement.netting.{NetPosition, NettingEngine, NettingException, SettlementType}

import java.time.format.DateTimeFormatter

/** Outcome of one settlement run. */
final case class RunResult(
    instructions: List[SettlementInstruction],
    offsets: List[NetPosition],
    exceptions: List[NettingException],
    tradeCount: Int
):
  /** How many settlement instructions netting saved compared with settling every trade gross. */
  def instructionsSaved: Int = tradeCount - instructions.size - exceptions.size

/** Pure orchestration: net → classify → enrich with SSIs → assign references. */
object SettlementRun:

  private val RefDate = DateTimeFormatter.ofPattern("yyMMdd")

  def run(trades: List[AffirmedTrade], ssis: SsiRepository): RunResult =
    val positions = NettingEngine.net(trades, ssis.nettingEligible)

    val classified: List[Either[NettingException, (NetPosition, SettlementType, Option[Ssi])]] = positions.map { p =>
      NettingEngine.classify(p).flatMap { settlementType =>
        if settlementType == SettlementType.FullyOffset then Right((p, settlementType, Option.empty[Ssi]))
        else
          ssis
            .find(p.key.counterparty, p.key.market, p.key.currency)
            .left
            .map(reason => NettingException(p, reason))
            .map(ssi => (p, settlementType, Option(ssi)))
      }
    }

    val exceptions = classified.collect { case Left(e) => e }
    val offsets    = classified.collect { case Right((p, SettlementType.FullyOffset, _)) => p }
    val toInstruct = classified.collect { case Right((p, t, Some(ssi))) => (p, t, ssi) }

    val instructions = toInstruct.zipWithIndex.map { case ((p, t, ssi), i) =>
      SettlementInstruction(reference(t, p, i + 1), t, p, ssi)
    }

    RunResult(instructions, offsets, exceptions, trades.size)

  /** SEME reference, max 16 characters: direction + settlement date + sequence, e.g. `R261216-0001`. */
  private def reference(t: SettlementType, p: NetPosition, seq: Int): String =
    val direction = if t == SettlementType.ReceiveVsPayment then "R" else "D"
    f"$direction${RefDate.format(p.key.settlementDate)}-$seq%04d"
