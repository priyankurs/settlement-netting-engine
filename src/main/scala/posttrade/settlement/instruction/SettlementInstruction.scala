package posttrade.settlement.instruction

import posttrade.settlement.domain.*
import posttrade.settlement.netting.{NetPosition, SettlementType}

import java.time.format.DateTimeFormatter

/** An instruction ready to send to the custodian. */
final case class SettlementInstruction(
    reference: String,
    settlementType: SettlementType,
    position: NetPosition,
    ssi: Ssi
):
  def messageType: String = settlementType match
    case SettlementType.ReceiveVsPayment => "MT541"
    case SettlementType.DeliverVsPayment => "MT543"
    case SettlementType.FullyOffset      => "-"

/** Lookup of standard settlement instructions. A missing SSI is one of the most common causes of settlement fails, so
  * it's reported as an exception, never defaulted.
  */
final class SsiRepository(ssis: List[Ssi]):
  private val byKey = ssis.map(s => (s.counterparty, s.market, s.currency) -> s).toMap

  def find(counterparty: String, market: Market, currency: String): Either[String, Ssi] =
    byKey
      .get((counterparty, market, currency))
      .toRight(s"No SSI for counterparty $counterparty in market $market / $currency")

  def nettingEligible(counterparty: String): Boolean =
    ssis.exists(s => s.counterparty == counterparty && s.nettingEligible)

/** Renders ISO 15022 MT541 (receive against payment) and MT543 (deliver against payment) message text (block 4).
  *
  * This is a representative subset of the mandatory sequences (GENL, TRADDET, FIAC, SETDET with SETPRTY and AMT),
  * not a full network-validated message.
  */
object Mt54xRenderer:

  private val SwiftDate = DateTimeFormatter.BASIC_ISO_DATE

  def render(i: SettlementInstruction): String =
    val p        = i.position
    val receive  = i.settlementType == SettlementType.ReceiveVsPayment
    val agentQualifier = if receive then "DEAG" else "REAG"

    List(
      ":16R:GENL",
      s":20C::SEME//${i.reference}",
      ":23G:NEWM",
      ":16S:GENL",
      ":16R:TRADDET",
      s":98A::SETT//${SwiftDate.format(p.key.settlementDate)}",
      s":98A::TRAD//${SwiftDate.format(p.latestTradeDate)}",
      s":35B:ISIN ${p.key.isin}",
      ":16S:TRADDET",
      ":16R:FIAC",
      s":36B::SETT//UNIT/${swiftAmount(p.netQuantity.abs)}",
      s":97A::SAFE//${i.ssi.safekeepingAccount}",
      ":16S:FIAC",
      ":16R:SETDET",
      ":22F::SETR//TRAD",
      ":16R:SETPRTY",
      s":95P::PSET//${p.key.market.placeOfSettlement}",
      ":16S:SETPRTY",
      ":16R:SETPRTY",
      s":95P::$agentQualifier//${i.ssi.counterpartyAgent}",
      ":16S:SETPRTY",
      ":16R:AMT",
      s":19A::SETT//${p.key.currency}${swiftAmount(p.netCash.abs)}",
      ":16S:AMT",
      ":16S:SETDET"
    ).mkString("\n")

  /** SWIFT amounts use a comma as decimal separator and always carry it, e.g. `1000,` or `189344,63`. */
  def swiftAmount(amount: BigDecimal): String =
    val plain = amount.bigDecimal.stripTrailingZeros.toPlainString
    if plain.contains('.') then plain.replace('.', ',') else plain + ","
