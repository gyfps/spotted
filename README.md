# Spotted

**Every receipt is a list of companies you pay. Spotted shows you who they are, what that money would be worth as their stock, and lets you own a slice of them on Solana.**

An Android app for the Solana Seeker, built for the *Long Tail* hackathon (CoinGecko × Superteam), Seeker Mobile Apps track.

![A Walmart receipt read on the phone with each listed company highlighted; who gets your money; Netflix as stock; the Coca-Cola page; buying KOx](docs/hero.gif)

[Download the APK](https://github.com/gyfps/spotted/releases/latest/download/spotted.apk) · [Demo video on X](https://x.com/edklwdjagio/status/2131076551718387852) · [How it works](#how-it-works)

## For judges

| | What to know |
|---|---|
| Try it in 30 seconds | Install [`spotted.apk`](https://github.com/gyfps/spotted/releases/latest/download/spotted.apk), open it, tap **Try a sample receipt**. Six sample receipts are bundled (Walmart, McDonald's, a pharmacy, a tilted photo of a Home Depot receipt, an Uber Eats e-mail, Costco); they go through the same on-device OCR as a photo. |
| No phone? | `spotted-emulator.apk` in the same release runs on an x86_64 Android emulator. Install Solana Mobile's [FakeWallet](https://github.com/solana-mobile/mobile-wallet-adapter/releases) to connect and sign without funds. |
| What is live | CoinGecko market data (daily file + live GeckoTerminal prices), Jupiter quotes and swap transactions on **mainnet**, signing over Mobile Wallet Adapter, Open Food Facts lookups. A real buy spends real USDC, SOL or SKR from your wallet, and about $2 of SOL is enough to try one: when a wallet connects, the buy switches to an amount and currency it can pay (a little SOL is kept for fees), and the app says so before you sign. |
| What is a sample | The six bundled receipts (rendered by [`scripts/make_samples.py`](scripts/make_samples.py)). In the demo video the wallet is FakeWallet, so the swap is signed but not sent. |
| Evidence | Every push builds the APK, runs the [unit tests](app/src/test/java/app/spotted/core/ReceiptParserTest.kt) and an [end-to-end run on an emulator](scripts/e2e.py) ([CI](https://github.com/gyfps/spotted/actions/workflows/android.yml)); screenshots of each step are pushed to the [`e2e` branch](https://github.com/gyfps/spotted/tree/e2e). Real paper too: 25 photos of real receipts from public GitHub repositories (Walmart, Costco, Sam's Club, Whole Foods) are read by ML Kit on an emulator and [replayed as a unit test](app/src/test/java/app/spotted/core/CorpusReplayTest.kt); the store and the total come out right on all 25. |
| No key in the app | CoinGecko's Pro API is called by a scheduled GitHub Action (the key is a repository secret) that publishes [`data/market.json`](data/market.json); the APK only reads that file and keyless endpoints. |

## How it meets the judging criteria

| Criterion | In Spotted |
|---|---|
| Usefulness | Turns something everyone already has, a receipt, into who got the money and what that money would be worth as their stock, and lets a newcomer own a slice of those companies for a few dollars without knowing a ticker. |
| CoinGecko data at work | CoinGecko prices and a year of daily closes for the 75 companies with a tokenized stock on Solana drive the shadow portfolio; GeckoTerminal gives live prices and pool depth; every buy is checked against CoinGecko's price before signing. |
| Execution | A native Android APK, built and tested on every push: unit tests, 25 real receipt photos replayed through on-device OCR, and an end-to-end run on an emulator with screenshots of every step. |
| Solana Mobile integration | Mobile Wallet Adapter (sign and send) on mainnet, SKR as a payment currency, the Seeker Genesis Token read on chain, Token-2022 balances, and phone-only surfaces: camera, share sheet, home-screen widget and a weekly notification. |
| Design and demo | One flow, scan → who got your money → own a slice, readable at a glance; six sample receipts so it can be judged without a receipt or funds; demo video linked above. |

## The idea, measured

Peter Lynch's advice was to buy what you know. Most people already pay the same few companies every week; they just never own any of them. Take the sample Walmart receipt ($52.07: Walmart $11.39, Coca-Cola $7.98, PepsiCo $5.76, P&G $26.94) and buy it every week for a year, then put the same dollars, on paper, into those four companies' stock at each week's close:

```
$ python3 scripts/backtest.py
52 weekly Walmart runs, 2025-12-16 to 2026-12-08
spent at listed companies: $2,605.13
the same dollars as their stock today: $2,886.13 (+10.8%)
  WMT  spent $  489.77  now $  510.61    +4.3%
  KO   spent $  414.96  now $  485.69   +17.0%
  PEP  spent $  299.52  now $  277.66    -7.3%
  PG   spent $1,400.88  now $1,612.17   +15.1%
prices: CoinGecko API, data/market.json updated 2026-12-08
```

Spending is gone the moment you pay. The same money as stock would have been $281.00 more a year later (and could as easily have been less: PepsiCo fell). Spotted makes that comparison for your own receipts, every day, and lets you close the gap a slice at a time.

**Buying the slice, measured too.** Every data build quotes a $10 USDC buy of each tokenized stock through Jupiter and compares the price per token with CoinGecko's. In the runs of 8–9 Dec 2026, across the 64 tokens Jupiter could route, the median buy cost **about 3% more than CoinGecko's price** and 38 were more than 1.5% over; the Backpack pools were the closest, mostly within 0.5% (`fair` in [`data/market.json`](data/market.json), per company as `prem`). That is why the buy sheet shows the premium for your exact amount before you sign, warns above 5%, and flags thin pools.

## What it does

1. **Scan a receipt.** Point the camera at a paper receipt, pick a screenshot of an e-mailed or delivery-app one (Uber Eats, Amazon…) from Photos or share it to Spotted, or tap *Try a sample receipt*. Text recognition runs on the phone; the picture never leaves it.
2. **See who got your money.** Spotted reprints the receipt with a highlighter over every line it recognised and splits the total between the listed companies behind it: the store (Walmart, McDonald's, Home Depot…), the brands on the item lines (Coke Zero → Coca-Cola, Doritos → PepsiCo, Tide → P&G, Ozempic → Novo Nordisk…), and the card network that took a fee.
3. **Watch your shadow portfolio.** Every dollar is bought, on paper, as that company's stock at the close of the day you spent it, and marked to today's price: *"If you'd owned what you bought: $212.70, +10.6% on $192.31 spent."*
4. **Own a slice for real.** Each company is a tokenized stock on Solana: an xStock (Backed) where there is one, otherwise a Backpack or Ondo Global Markets token. Companies whose token has no Solana pool yet (most Ondo tokens) are tracked but not bought. One tap gets a Jupiter quote in USDC, SOL or SKR (on connect, the buy switches to a currency and amount your wallet can actually pay), your Seeker wallet signs it over Mobile Wallet Adapter, and the slice lands in your wallet. *"What you spent"* is one of the amounts: buy back what you just paid them. Before you sign, a **fair-price check** compares what the route charges per token with CoinGecko's price and warns when it is more than 5% above.
5. **Fix what it got wrong.** Tap any line of the reprinted receipt to give it to another company, or to none; the split is recomputed on the spot.
6. **Subscriptions count too.** Add Netflix, Prime, iCloud, Game Pass, Claude Pro… and the shadow portfolio buys their stock on each monthly payment day: *"Netflix has cost you $215.88 in 12 months. As NFLX, bought each payment day: $165.01 (−23.6%)."*
7. **Spot products, too.** Point at a barcode or a brand on a label: *"Doritos is made by PepsiCo."*
8. **Keep it on your home screen.** A widget with your shadow portfolio, and a Sunday digest: *"This week: $84 to 6 companies. As their stock instead: +$1.20."*

## How Solana Mobile is used

- **Started from Solana Mobile's Kotlin Compose Minimal template** (`npx solana-mobile@latest create`): same Gradle, AGP, Kotlin and Compose setup, and its Seeker Connect wiring. Everything else in the app is new, built from 1 Dec 2026.
- **Seeker Connect / Mobile Wallet Adapter** ([`AppViewModel.kt`](app/src/main/java/app/spotted/AppViewModel.kt)): connect, restore the session, and `signAndSendTransactions` for the Jupiter swap (falling back to sign-then-send for wallets that only sign). Mainnet. No keys in the app. The identity is verified with [Digital Asset Links](https://gyfps.github.io/.well-known/assetlinks.json).
- **SKR:** every company can be bought with SKR, quoted by Jupiter and priced with CoinGecko's SKR price.
- **Seeker Genesis Token:** if the connected wallet holds one (checked onchain: mint authority, metadata pointer and token group, as in Solana Mobile's docs), the app shows a Seeker badge and pays with SKR by default.
- **Token-2022 balances:** tokenized stocks are Token-2022 mints (with their own decimals); the app reads both token programs to show what you really own.
- **Phone-only surfaces:** camera and on-device OCR, the system share sheet ("Scan with Spotted" on any image), a home-screen widget (Glance) and a Sunday notification (WorkManager).
- **dApp Store ready:** listing, icon, banner and screenshots in [`dapp-store/`](dapp-store), privacy and terms pages on the [site](https://gyfps.github.io/spotted).

## How the CoinGecko API is used

| Data | Endpoint | Where |
|---|---|---|
| Prices, 24h/7d/30d change, token market cap and volume for 75 companies (xStocks, Backpack, Ondo) | `GET /coins/markets?ids=…&price_change_percentage=24h,7d,30d,1y` | daily job → app |
| Solana mint of each tokenized stock | `GET /coins/list?include_platform=true` | daily job |
| One year of daily closes per company (the shadow portfolio buys at these), smoothed for misprints | `GET /coins/{id}/market_chart?days=365&interval=daily` once per company, then topped up daily from `GET /coins/markets?sparkline=true` | daily job → app |
| EUR/GBP receipts converted to USD | `GET /exchange_rates` | daily job → app |
| SKR and SOL prices, to quote purchases in SKR or SOL | `GET /simple/price?ids=seeker,solana` | daily job → app |
| Liquidity, volume, top pool and DEX of each token on Solana | GeckoTerminal `GET /networks/solana/tokens/multi/{mints}` | daily job → app |
| Live prices while the app is open (ignored if more than 20% off CoinGecko's, so a thin pool can't fake a move) | GeckoTerminal `GET /simple/networks/solana/token_price/{mints}` | app, every 5 minutes |
| Fair-price check: what a buy really costs per token against CoinGecko's price | CoinGecko price above vs a Jupiter quote | daily job (all tokens, `fair`) and app (your exact amount, before you sign) |

The daily job ([`scripts/build-data.mjs`](scripts/build-data.mjs), run by [`.github/workflows/data.yml`](.github/workflows/data.yml)) writes [`data/market.json`](data/market.json). The app ships a snapshot of it and downloads the fresh one at launch, so it works offline and **no API key is ever in the APK**. The job uses `COINGECKO_API_KEY` (Pro or Demo, detected with `/ping`) when the repository has one, and the keyless public API otherwise; here it runs on the Pro API several times a day.

## How it works

```
receipt photo ──ML Kit OCR (on device)──► lines with boxes
   └─► ReceiptParser: rows, prices, total, date, currency, header/store
          └─► Catalog: 75 companies × ~600 brand, store and receipt spellings (data/brands.json)
                 ├─► who got the money (store gets what is left after the named brands)
                 └─► Shadow: buy each amount at the close of that day (CoinGecko history)
company ──Jupiter quote (USDC, SOL or SKR → tokenized stock)──► Seeker Connect (MWA) signs ──► Solana
```

- **Brand map.** [`data/brands.json`](data/brands.json) maps what people buy to who earns it: products (Sprite, Pampers, Gatorade, Ozempic, Marlboro…), stores and services (Walmart, Sam's Club, McDonald's, Uber Eats, Netflix, Starlink, Claude…) and card networks. Ordinary words that are also brands (*Apple*, *Always*, *Dawn*) only count in a receipt's header or on a product label, so a line of "APPLES GALA" stays fruit.
- **Parsing receipts from the real world:** labels and prices are separate OCR boxes, so rows are rebuilt by height; US and European number formats (`1,234.50` / `1.234,50`), day-first or month-first dates, trailing tax codes, quantities, and OCR slips in store names ("dALMART" → Walmart) and brands ("0ZEMPIC" → Ozempic), prices with stray marks glued on ("TOTAL 26.60lo"), and a total rebuilt from subtotal and tax when the TOTAL line is smudged.
- **When the logo is unreadable:** store logos are pictures and often OCR as noise ("COSTS" for COSTCO), so each chain is also recognised by its own boilerplate: Walmart's `ST# … OP#` and `TC#` lines, Costco's `KS` items and "Bottom of Basket", Whole Foods' `TAX … BAL`.
- **The barcode number names the maker:** Walmart prints each item's UPC next to a cryptic name, and its first six digits are the maker's GS1 company prefix. `DAUN ORIG 003700011045` is Dawn, so P&G; `PAPER TOWEL 003700074637` is Bounty, P&G again.
- **Everything stays on the phone:** scans and the shadow portfolio are a JSON file in app storage. The only network calls are market data, Open Food Facts (barcode lookups), Jupiter and Solana RPC.

Code map: [`core/`](app/src/main/java/app/spotted/core) (catalog, receipt parser, shadow portfolio: plain Kotlin, unit-tested), [`scan/`](app/src/main/java/app/spotted/scan) (ML Kit, Open Food Facts), [`chain/`](app/src/main/java/app/spotted/chain) (Jupiter, RPC), [`ui/`](app/src/main/java/app/spotted/ui) (Compose), [`widget/`](app/src/main/java/app/spotted/widget), [`work/`](app/src/main/java/app/spotted/work).

## Demo

**[Watch the 2½-minute demo on X](https://x.com/edklwdjagio/status/2131076551718387852)** (also in the repo as [`docs/demo.mp4`](docs/demo.mp4)): receipts scanned and a line fixed, an e-mailed Uber Eats receipt, a Netflix subscription, the shadow portfolio, a company, a quote in USDC, SKR and SOL with the fair-price check, signing over Mobile Wallet Adapter, a product, the digest and the widget. Recorded on an Android emulator by [`scripts/demo.py`](scripts/demo.py) in CI, with Solana Mobile's FakeWallet standing in for a funded Seeker wallet.

<details><summary>Every screen, from the latest end-to-end run</summary>

| Receipt | Fix a line | E-mailed receipt | Subscription | Shadow portfolio |
|---|---|---|---|---|
| ![](docs/result.png) | ![](docs/fix.png) | ![](docs/ubereats.png) | ![](docs/subscription.png) | ![](docs/home.png) |

| Company | Own a slice | Product | Digest | Widget |
|---|---|---|---|---|
| ![](docs/company.png) | ![](docs/buy.png) | ![](docs/product.png) | ![](docs/digest.png) | ![](docs/widget.png) |

</details>

## Install

Download [`spotted.apk`](https://github.com/gyfps/spotted/releases/latest/download/spotted.apk) on the phone and open it (allow installs from your browser). Android 8 or newer. No receipt at hand? Tap **Try a sample receipt**.

## Build

Requirements: JDK 17+, Android SDK (compile SDK 37), Node 20+ for the data job.

```bash
git clone https://github.com/gyfps/spotted && cd spotted
cp .env.example .env            # optional: a CoinGecko key for the data job
node scripts/build-data.mjs     # refresh market data (or use the committed snapshot)
./gradlew testDebugUnitTest     # parser, matcher and shadow-portfolio tests
./gradlew assembleRelease       # app/build/outputs/apk/release/app-release.apk
```

`-PrpcUrl=https://…` points the app at your own Solana RPC (default: the public mainnet endpoint).

## Tested on an emulator, every push

[`.github/workflows/android.yml`](.github/workflows/android.yml) builds the APK, runs the unit tests, and then drives the release build on an Android 14 emulator with Solana Mobile's **FakeWallet** ([`scripts/e2e.py`](scripts/e2e.py)): scan four receipts and fix a line, read an e-mailed receipt from Photos, add a subscription, open a company, quote in USDC and SKR, connect over MWA, sign the swap, preview the digest, pin the widget and spot a product from a photo. Every step is checked on screen and screenshotted.

## Limits, honestly

- The tokens are tokenized shares issued by Backed (xStocks), Backpack and Ondo Global Markets; they are not offered to US persons. Spotted shows prices and builds swaps; it is not investment advice.
- The shadow portfolio buys at the daily close of the token on CoinGecko, which tracks but is not identical to the listed share.
- The brand map covers the 75 companies that have a tokenized stock on Solana (Costco, Starbucks, Nike, Disney, Chipotle, Temu and Spotify among them). Money spent elsewhere is shown as "went to companies without a tokenized stock yet".
- OCR on crumpled or faded receipts will miss lines; the reprint shows exactly what was read, and any line can be reassigned with a tap.
- On real receipts most item names are store abbreviations ("FF BS BREAST", "HATH BXR 3PK"). Spotted names the brands it can be sure of, by name or by barcode prefix, and leaves the rest with the store rather than guess.

## Credits

Market data: [CoinGecko API](https://www.coingecko.com/en/api) and [GeckoTerminal](https://www.geckoterminal.com). Swaps: [Jupiter](https://jup.ag). Tokenized stocks: [xStocks](https://xstocks.com), Backpack, Ondo Global Markets. Wallet: [Seeker Connect / Mobile Wallet Adapter](https://docs.solanamobile.com). Barcodes: [Open Food Facts](https://world.openfoodfacts.org) (ODbL). Text and barcode recognition: Google ML Kit. Fonts: Schibsted Grotesk and Martian Mono (SIL OFL). Company names and brands belong to their owners; Spotted is not affiliated with any of them.

MIT licensed.
