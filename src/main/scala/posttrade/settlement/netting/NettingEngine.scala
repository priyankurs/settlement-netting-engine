package posttrade.settlement.netting

import posttrade.settlement.calendar.BusinessCalendar
import posttrade.settlement.domain.*

import java.time.LocalDate

/** Trades are netted only when everything that ends up on the settlement instruction is identical. */
final case class NettingKey(
    counterparty: String,
    account: String,
    isin: String,
    market: Market,
    currency: String,
    settlementDate: LocalDate
)

/** Result of netting one group of trades. Quantity and cash are signed from our point of view. */
final case class NetPosition(
    key: NettingKey,
    trades: List[AffirmedTrade],
    netQuantity: BigDecimal,
    netCash: BigDecimal
):
  def tradeRefs: List[String]     = trades.map(_.ref)
  def latestTradeDate: LocalDate  = trades.map(_.tradeDate).maxBy(_.toEpochDay)
  def instrumentClass: InstrumentClass = trades.head.instrumentClass

/** What, if anything, has to be instructed for a net position. */
enum SettlementType:
  /** We receive securities and pay cash (MT541 RVP). */
  case ReceiveVsPayment

  /** We deliver securities and receive cash (MT543 DVP). */
  case DeliverVsPayment

  /** Buys and sells cancel out completely; nothing to settle. */
  case FullyOffset

/** A position that cannot be instructed automatically and needs an operations decision. */
final case class NettingException(position: NetPosition, reason: String)

object NettingEngine:

  /** Groups trades by [[NettingKey]] and nets them. Counterparties without a netting agreement settle gross: one
    * position per trade.
    *
    * @param nettingEligible
    *   counterparty → whether a netting agreement is in place
    */
  def net(trades: List[AffirmedTrade], nettingEligible: String => Boolean): List[NetPosition] =
    val (nettable, gross) = trades.partition(t => nettingEligible(t.counterparty))

    val netted = nettable
      .groupBy(keyOf)
      .toList
      .map { case (key, group) => position(key, group) }

    val grossPositions = gross.map(t => position(keyOf(t), List(t)))

    (netted ++ grossPositions).sortBy(p => (p.key.settlementDate.toEpochDay, p.key.counterparty, p.key.isin))

  /** Decides the settlement type for a position, or explains why it can't be instructed automatically. */
  def classify(p: NetPosition): Either[NettingException, SettlementType] =
    val q = p.netQuantity.signum
    val c = p.netCash.signum
    (q, c) match
      case (0, 0)   => Right(SettlementType.FullyOffset)
      case (1, -1)  => Right(SettlementType.ReceiveVsPayment)
      case (-1, 1)  => Right(SettlementType.DeliverVsPayment)
      case (0, _)   => Left(NettingException(p, s"securities net to zero but cash of ${p.netCash} remains: needs a payment"))
      case (_, 0)   => Left(NettingException(p, "net position would settle free of payment: needs approval"))
      case _        => Left(NettingException(p, "securities and cash move in the same direction: check bookings"))

  private def keyOf(t: AffirmedTrade): NettingKey =
    NettingKey(
      t.counterparty,
      t.account,
      t.isin,
      t.market,
      t.currency,
      BusinessCalendar.settlementDate(t.market, t.tradeDate)
    )

  private def position(key: NettingKey, group: List[AffirmedTrade]): NetPosition =
    NetPosition(key, group.sortBy(_.ref), group.map(_.signedQuantity).sum, group.map(_.signedCash).sum)
