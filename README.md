# Settlement Netting Engine

[![CI](https://github.com/priyankurs/settlement-netting-engine/actions/workflows/ci.yml/badge.svg)](https://github.com/priyankurs/settlement-netting-engine/actions/workflows/ci.yml)

The end-of-day **settlement run** that follows affirmation. It works out contractual settlement dates against market
holiday calendars, enriches trades with standard settlement instructions (SSIs), nets buys and sells per counterparty,
ISIN and value date, and generates **ISO 15022 MT541 / MT543** instructions for the custodian. Anything that can't go
straight through lands on an exception list. For EU deliveries it also estimates **CSDR** cash-penalty exposure.

Scala 3, Cats Effect, FS2.

## What it demonstrates

| Area | How |
|---|---|
| Settlement cycles and calendars | US T+1; UK and EU T+2 (both scheduled to move to T+1 in October 2027, which is a one-line change). Weekends, Christmas, the UK substitute Boxing Day and Easter on TARGET2 are all handled and tested |
| SSI enrichment | Looked up by counterparty, market and currency. A missing SSI is an exception, never a default, because it's one of the most common causes of fails |
| Netting | Netting key = counterparty, account, ISIN, market, currency, settlement date. Counterparties without a netting agreement settle gross |
| Direction logic | Net receive with payment → `MT541` RVP. Net deliver against cash → `MT543` DVP. Fully offset → no instruction. Cash with no securities, free of payment, or securities and cash moving the same way → exception |
| Message generation | MT541 / MT543 block 4 with GENL, TRADDET, FIAC and SETDET (PSET, DEAG / REAG, settlement amount) and SWIFT decimal-comma amounts |
| CSDR settlement discipline | Lack-of-securities penalty by instrument class, lack-of-cash penalty, fails ageing in business days, applied only where the regime applies (EU CSDs, not CREST or DTC) |
| Testing | ScalaCheck properties: netting conserves securities and cash, and every trade lands in exactly one position. Plus calendar edge cases, message content and an end-to-end check on the sample data |

## Flow

```mermaid
flowchart LR
    T[Affirmed trades] --> SD[Settlement date<br/>T+n business days]
    SD --> N[Net by counterparty /<br/>account / ISIN / value date]
    S[(SSI database)] --> E
    N --> C{Classify}
    C -->|RVP / DVP| E[Enrich with SSI]
    C -->|fully offset| O[No instruction]
    C -->|cash only, FOP,<br/>inconsistent| X[Exceptions]
    E -->|SSI found| M[MT541 / MT543]
    E -->|SSI missing| X
    M --> P[CSDR exposure<br/>EU deliveries]
```

## Running it

```bash
sbt test
sbt "run sample-data/affirmed-trades.csv sample-data/ssi.csv target/settlement"
```

The sample run (checked by `InstructionSuite`) turns **11 trades into 5 instructions**:

| Trades | What happens | Output |
|---|---|---|
| T1, T2, T3: AAPL buy 1000, buy 500, sell 300 | Netted: receive 1200, pay 227,237.42 USD | `MT541 R261216-0001` |
| T4, T5: MSFT buy 200, sell 200 at the same price | Fully offset | nothing to settle |
| T6, T7: SAP sell 800, buy 300 (EU) | Netted: deliver 500, receive 66,229.53 EUR | `MT543 D261217-0004`, CSDR exposure ≈ 6.62 EUR/day |
| T8, T9: BAE buy 5000, sell 2000 (UK) | No netting agreement, so settled gross | `MT541 R261217-0002`, `MT543 D261217-0003` |
| T10: TSLA from a broker with no US SSI | Exception: no SSI | manual |
| T11: AAPL traded 24 Dec | T+1 rolls over Christmas and the weekend to 28 Dec | `MT541 R261228-0005` |

The process exits with code `2` when there are exceptions, so a scheduler can alert on it.

Example output for the netted AAPL position:

```
:16R:GENL
:20C::SEME//R261216-0001
:23G:NEWM
:16S:GENL
:16R:TRADDET
:98A::SETT//20261216
:98A::TRAD//20261215
:35B:ISIN US0378331005
:16S:TRADDET
:16R:FIAC
:36B::SETT//UNIT/1200,
:97A::SAFE//FUNDA-DTC-001
:16S:FIAC
:16R:SETDET
:22F::SETR//TRAD
:16R:SETPRTY
:95P::PSET//DTCYUS33
:16S:SETPRTY
:16R:SETPRTY
:95P::DEAG//BRKAUS33
:16S:SETPRTY
:16R:AMT
:19A::SETT//USD227237,42
:16S:AMT
:16S:SETDET
```

## Project layout

```
src/main/scala/posttrade/settlement/
  domain/        Market (cycle, PSET, CSDR flag), AffirmedTrade, Ssi, InstrumentClass
  calendar/      BusinessCalendar: business-day arithmetic and settlement dates
  netting/       NettingEngine: grouping, netting, classification
  instruction/   SsiRepository, SettlementInstruction, Mt54xRenderer
  penalty/       CsdrPenalty: rates, daily and accrued penalties
  SettlementRun  Pure orchestration: net → classify → enrich → reference
  Main           FS2 batch runner
```

## Notes and scope

- Holiday lists cover the demo window only. In production they would come from a reference-data feed.
- CSDR penalty rates are configuration (`PenaltyRates`) taken from the delegated regulation. The regime is under
  review, so check the current values before relying on them.
- The MT54x output is a representative subset of the mandatory sequences, not a network-validated message.
  An ISO 20022 `sese.023` renderer could sit behind the same `SettlementInstruction`.

## Possible extensions

- Settlement status feed (MT548 / MT544-547) to track matched, settled and failed instructions, and age fails
- Partial settlement and hold / release
- Cash netting across ISINs for FX or for counterparties with payment netting agreements
- Kafka input from the confirmation service, so affirmed trades flow straight into settlement
