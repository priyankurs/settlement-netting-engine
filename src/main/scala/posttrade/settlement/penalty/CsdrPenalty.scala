package posttrade.settlement.penalty

import posttrade.settlement.domain.{InstrumentClass, Market}
import posttrade.settlement.netting.NetPosition

import scala.math.BigDecimal.RoundingMode

/** EU CSDR settlement discipline: daily cash penalties on failed settlement instructions.
  *
  *   - lack of securities: reference value of the missing securities × a rate set by instrument class
  *   - lack of cash: the cash amount × a daily rate derived from the central bank's overnight credit rate
  *
  * The default securities rates follow Commission Delegated Regulation (EU) 2017/389. They're configuration, not
  * constants: check the current values before relying on them, because the regime is under review.
  */
final case class PenaltyRates(securitiesBps: Map[InstrumentClass, BigDecimal])

object PenaltyRates:
  val Default: PenaltyRates = PenaltyRates(
    Map(
      InstrumentClass.LiquidShare          -> BigDecimal("1.0"),
      InstrumentClass.IlliquidShare        -> BigDecimal("0.5"),
      InstrumentClass.SmeGrowthMarketShare -> BigDecimal("0.25"),
      InstrumentClass.SovereignDebt        -> BigDecimal("0.10"),
      InstrumentClass.CorporateDebt        -> BigDecimal("0.20"),
      InstrumentClass.SmeGrowthMarketDebt  -> BigDecimal("0.15"),
      InstrumentClass.Other                -> BigDecimal("0.5")
    )
  )

object CsdrPenalty:

  private val Bps = BigDecimal(10000)

  /** Daily penalty for failing to deliver securities, in settlement currency, rounded to cents.
    *
    * @param referencePrice
    *   the instrument's reference price for that day (normally the closing price on the most relevant market)
    */
  def lackOfSecurities(
      quantity: BigDecimal,
      referencePrice: BigDecimal,
      instrumentClass: InstrumentClass,
      rates: PenaltyRates = PenaltyRates.Default
  ): BigDecimal =
    val rate = rates.securitiesBps.getOrElse(instrumentClass, rates.securitiesBps(InstrumentClass.Other))
    (quantity.abs * referencePrice * rate / Bps).setScale(2, RoundingMode.HALF_UP)

  /** Daily penalty for failing to pay cash. `dailyRate` is a fraction, e.g. 0.0001 for 1 bp per day. */
  def lackOfCash(cashAmount: BigDecimal, dailyRate: BigDecimal): BigDecimal =
    (cashAmount.abs * dailyRate.max(0)).setScale(2, RoundingMode.HALF_UP)

  /** Exposure if a delivery from us fails for one business day, using the trade price as a proxy for the reference
    * price. `None` outside the EU penalty regime or when we are not delivering securities.
    */
  def deliveryFailExposure(p: NetPosition, rates: PenaltyRates = PenaltyRates.Default): Option[BigDecimal] =
    Option.when(p.key.market.csdrPenaltiesApply && p.netQuantity < 0) {
      val vwap = p.trades.map(t => t.quantity * t.price).sum / p.trades.map(_.quantity).sum
      lackOfSecurities(p.netQuantity, vwap, p.instrumentClass, rates)
    }

  /** Accrued penalty over a fail of `businessDays` days at a constant reference price. */
  def accrued(dailyPenalty: BigDecimal, businessDays: Int): BigDecimal = dailyPenalty * businessDays

  def appliesTo(market: Market): Boolean = market.csdrPenaltiesApply
