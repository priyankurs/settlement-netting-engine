package posttrade.settlement.io

import cats.syntax.all.*
import posttrade.settlement.RunResult
import posttrade.settlement.domain.*
import posttrade.settlement.penalty.CsdrPenalty

import java.time.LocalDate
import scala.util.Try

object Csv:

  /** ref,counterparty,account,isin,market,side,quantity,price,currency,trade_date,net_amount,instrument_class */
  def parseTrade(line: String): Either[String, AffirmedTrade] =
    val c = line.split(",", -1).map(_.trim)
    if c.length != 12 then Left(s"expected 12 columns, found ${c.length}")
    else
      for
        market <- enumValue("market", c(4), Market.values)
        side   <- enumValue("side", c(5), Side.values)
        qty    <- decimal("quantity", c(6))
        price  <- decimal("price", c(7))
        date   <- Try(LocalDate.parse(c(9))).toEither.leftMap(_ => s"trade_date '${c(9)}' is not yyyy-MM-dd")
        net    <- decimal("net_amount", c(10))
        cls    <- enumValue("instrument_class", c(11), InstrumentClass.values)
      yield AffirmedTrade(c(0), c(1), c(2), c(3), market, side, qty, price, c(8), date, net, cls)

  /** counterparty,market,currency,safekeeping_account,counterparty_agent,netting_eligible */
  def parseSsi(line: String): Either[String, Ssi] =
    val c = line.split(",", -1).map(_.trim)
    if c.length != 6 then Left(s"expected 6 columns, found ${c.length}")
    else
      for
        market   <- enumValue("market", c(1), Market.values)
        eligible <- c(5).toBooleanOption.toRight(s"netting_eligible '${c(5)}' is not true/false")
      yield Ssi(c(0), market, c(2), c(3), c(4), eligible)

  val SummaryHeader: String =
    "reference,message_type,counterparty,isin,settlement_date,net_quantity,net_cash,currency,trades,csdr_penalty_per_day"

  def summaryLines(result: RunResult): List[String] =
    result.instructions.map { i =>
      val p = i.position
      List(
        i.reference,
        i.messageType,
        p.key.counterparty,
        p.key.isin,
        p.key.settlementDate.toString,
        p.netQuantity.bigDecimal.toPlainString,
        p.netCash.bigDecimal.toPlainString,
        p.key.currency,
        p.tradeRefs.mkString("|"),
        CsdrPenalty.deliveryFailExposure(p).fold("")(_.bigDecimal.toPlainString)
      ).mkString(",")
    }

  private def enumValue[E](name: String, raw: String, values: Array[E]): Either[String, E] =
    values.find(_.toString.equalsIgnoreCase(raw)).toRight(s"$name '$raw' is not one of ${values.mkString("/")}")

  private def decimal(name: String, raw: String): Either[String, BigDecimal] =
    Try(BigDecimal(raw)).toEither.leftMap(_ => s"$name '$raw' is not a number")
