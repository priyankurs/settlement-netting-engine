package posttrade.settlement

import posttrade.settlement.domain.*
import posttrade.settlement.instruction.SsiRepository

import java.time.LocalDate

object Fixtures:

  val TradeDate: LocalDate = LocalDate.of(2026, 12, 15) // Tuesday

  def trade(
      ref: String,
      side: Side,
      quantity: BigDecimal,
      price: BigDecimal,
      commission: BigDecimal = 0,
      market: Market = Market.US,
      counterparty: String = "BRKAUS33",
      isin: String = "US0378331005",
      currency: String = "USD",
      tradeDate: LocalDate = TradeDate,
      instrumentClass: InstrumentClass = InstrumentClass.LiquidShare
  ): AffirmedTrade =
    val gross = quantity * price
    val net   = if side == Side.Buy then gross + commission else gross - commission
    AffirmedTrade(ref, counterparty, "FUND-A", isin, market, side, quantity, price, currency, tradeDate, net, instrumentClass)

  val ssis: SsiRepository = SsiRepository(
    List(
      Ssi("BRKAUS33", Market.US, "USD", "FUNDA-DTC-001", "BRKAUS33", nettingEligible = true),
      Ssi("BRKBGB2L", Market.UK, "GBP", "FUNDA-CREST-01", "BRKBGB2L", nettingEligible = false),
      Ssi("BRKCDEFF", Market.EU, "EUR", "FUNDB-CBF-001", "BRKCDEFF", nettingEligible = true)
    )
  )
