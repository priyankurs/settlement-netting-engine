package posttrade.settlement.domain

import java.time.LocalDate

enum Side:
  case Buy, Sell

/** Settlement market. Each has a standard settlement cycle and a CSD that acts as place of settlement (PSET).
  *
  * Cycles as of December 2026: the US moved to T+1 in May 2024; the UK and EU are scheduled to move from T+2 to T+1
  * in October 2027, at which point only `settlementCycle` needs to change.
  */
enum Market(val settlementCycle: Int, val placeOfSettlement: String, val csdrPenaltiesApply: Boolean):
  case US extends Market(1, "DTCYUS33", csdrPenaltiesApply = false) // DTC
  case UK extends Market(2, "CRSTGB22", csdrPenaltiesApply = false) // CREST (UK did not adopt the CSDR penalty regime)
  case EU extends Market(2, "DAKVDEFF", csdrPenaltiesApply = true)  // Clearstream Banking Frankfurt

/** Instrument categories used to pick the CSDR cash-penalty rate for a lack of securities. */
enum InstrumentClass:
  case LiquidShare, IlliquidShare, SmeGrowthMarketShare, SovereignDebt, CorporateDebt, SmeGrowthMarketDebt, Other

/** A trade that has been affirmed by both sides and is ready for settlement. */
final case class AffirmedTrade(
    ref: String,
    counterparty: String,
    account: String,
    isin: String,
    market: Market,
    side: Side,
    quantity: BigDecimal,
    price: BigDecimal,
    currency: String,
    tradeDate: LocalDate,
    netAmount: BigDecimal,
    instrumentClass: InstrumentClass
):
  /** Signed from our point of view: + we receive securities, - we deliver. */
  def signedQuantity: BigDecimal = if side == Side.Buy then quantity else -quantity

  /** Signed from our point of view: + we receive cash, - we pay. */
  def signedCash: BigDecimal = if side == Side.Buy then -netAmount else netAmount

/** Standard settlement instructions agreed with a counterparty for a market.
  *
  * @param safekeepingAccount
  *   our account at our custodian (97A::SAFE)
  * @param counterpartyAgent
  *   the counterparty's settlement agent BIC (95P::DEAG when we receive, 95P::REAG when we deliver)
  * @param nettingEligible
  *   whether a netting agreement exists with this counterparty
  */
final case class Ssi(
    counterparty: String,
    market: Market,
    currency: String,
    safekeepingAccount: String,
    counterpartyAgent: String,
    nettingEligible: Boolean
)
