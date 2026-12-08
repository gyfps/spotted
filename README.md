# Spotted

**Every receipt is a list of companies you pay. Spotted shows you who they are, what that money would be worth as their stock, and lets you own a slice of them on Solana.**

An Android app for the Solana Seeker, built for the *Long Tail* hackathon (CoinGecko × Superteam), Seeker Mobile Apps track.

![Spotted: receipt, who got your money, shadow portfolio, company, buy](docs/screens.png)

[Download the APK](https://github.com/gyfps/spotted/releases/latest/download/spotted.apk) · [Demo video](#demo) · [How it works](#how-it-works)

## What it does

1. **Scan a receipt.** Point the camera at a receipt, share a screenshot of an e-mailed one, or tap *Try a sample receipt*. Text recognition runs on the phone; the picture never leaves it.
2. **See who got your money.** Spotted reprints the receipt with a highlighter over every line it recognised and splits the total between the listed companies behind it: the store (Walmart, McDonald's, Home Depot…), the brands on the item lines (Coke Zero → Coca-Cola, Doritos → PepsiCo, Tide → P&G, Ozempic → Novo Nordisk…), and the card network that took a fee.
3. **Watch your shadow portfolio.** Every dollar is bought, on paper, as that company's stock at the close of the day you spent it, and marked to today's price: *"If you'd owned what you bought: $212.70, +10.6% on $192.31 spent."*
4. **Own a slice for real.** Each company is a tokenized stock on Solana (xStocks). One tap gets a Jupiter quote in USDC or SKR, your Seeker wallet signs it over Mobile Wallet Adapter, and the slice lands in your wallet. *"What you spent"* is one of the amounts: buy back what you just paid them. Before you sign, a **fair-price check** compares what the route charges per token with CoinGecko's price and warns when it is more than 1.5% above.
5. **Spot products, too.** Point at a barcode or a brand on a label: *"Doritos is made by PepsiCo."*
6. **Keep it on your home screen.** A widget with your shadow portfolio, and a Sunday digest: *"This week: $84 to 6 companies. As their stock instead: +$1.20."*

## Why it's built for Seeker

- **Camera-first, phone-only:** a receipt is a paper thing you hold next to your phone. ML Kit reads it offline, on the device.
- **Seeker Connect / Mobile Wallet Adapter:** connect and sign with the Seeker's Seed Vault wallet (or any MWA wallet). No keys in the app.
- **SKR as a way to pay:** quote and buy any company's xStock with SKR, routed by Jupiter.
- **Android-native surfaces:** home-screen widget (Glance), weekly notification (WorkManager), and the system share sheet ("Scan with Spotted" on any image).

## How CoinGecko data is used

| Data | Endpoint | Where |
|---|---|---|
| Prices, 24h/7d/30d change, xStock market cap and volume for 56 companies | `GET /coins/markets?ids=…&price_change_percentage=24h,7d,30d,1y` | daily job → app |
| Solana mint of each xStock | `GET /coins/list?include_platform=true` | daily job |
| One year of daily closes per company (the shadow portfolio buys at these) | `GET /coins/{id}/market_chart?days=365&interval=daily` | daily job → app |
| EUR/GBP receipts converted to USD | `GET /exchange_rates` | daily job → app |
| SKR price, to quote purchases in SKR | `GET /simple/price?ids=seeker` | daily job → app |
| Liquidity and volume of each xStock on Solana | GeckoTerminal `GET /networks/solana/tokens/multi/{mints}` | daily job → app |
| Live prices while the app is open | GeckoTerminal `GET /simple/networks/solana/token_price/{mints}` | app, every 5 minutes |

The daily job ([`scripts/build-data.mjs`](scripts/build-data.mjs), run by [`.github/workflows/data.yml`](.github/workflows/data.yml)) writes [`data/market.json`](data/market.json). The app ships a snapshot of it and downloads the fresh one at launch, so it works offline and **no API key is ever in the APK**. The job uses `COINGECKO_API_KEY` when the repository has one, and the keyless public API otherwise.

## How it works

```
receipt photo ──ML Kit OCR (on device)──► lines with boxes
   └─► ReceiptParser: rows, prices, total, date, currency, header/store
          └─► Catalog: 56 companies × ~500 brand, store and receipt spellings (data/brands.json)
                 ├─► who got the money (store gets what is left after the named brands)
                 └─► Shadow: buy each amount at the close of that day (CoinGecko history)
company ──Jupiter quote (USDC or SKR → xStock)──► Seeker Connect (MWA) signs ──► Solana
```

- **Brand map.** [`data/brands.json`](data/brands.json) maps what people buy to who earns it: products (Sprite, Pampers, Gatorade, Ozempic, Marlboro…), stores and services (Walmart, Sam's Club, McDonald's, Uber Eats, Netflix, Starlink, Claude…) and card networks. Ordinary words that are also brands (*Apple*, *Always*, *Dawn*) only count in a receipt's header or on a product label, so a line of "APPLES GALA" stays fruit.
- **Parsing receipts from the real world:** labels and prices are separate OCR boxes, so rows are rebuilt by height; US and European number formats (`1,234.50` / `1.234,50`), day-first or month-first dates, trailing tax codes, quantities, and OCR slips in store names ("dALMART" → Walmart) and brands ("0ZEMPIC" → Ozempic).
- **Everything stays on the phone:** scans and the shadow portfolio are a JSON file in app storage. The only network calls are market data, Open Food Facts (barcode lookups), Jupiter and Solana RPC.

Code map: [`core/`](app/src/main/java/app/spotted/core) (catalog, receipt parser, shadow portfolio: plain Kotlin, unit-tested), [`scan/`](app/src/main/java/app/spotted/scan) (ML Kit, Open Food Facts), [`chain/`](app/src/main/java/app/spotted/chain) (Jupiter, RPC), [`ui/`](app/src/main/java/app/spotted/ui) (Compose), [`widget/`](app/src/main/java/app/spotted/widget), [`work/`](app/src/main/java/app/spotted/work).

## Demo

**[Watch the 2-minute demo (docs/demo.mp4)](docs/demo.mp4)**: four receipts scanned, the shadow portfolio, a company, a quote in USDC and SKR, signing over Mobile Wallet Adapter, a product, the digest and the widget. Recorded on an Android emulator by [`scripts/demo.py`](scripts/demo.py) in CI, with Solana Mobile's FakeWallet standing in for a funded Seeker wallet.

| Receipt | Shadow portfolio | Company | Own a slice | Product | Digest | Widget |
|---|---|---|---|---|---|---|
| ![](docs/result.png) | ![](docs/home.png) | ![](docs/company.png) | ![](docs/buy.png) | ![](docs/product.png) | ![](docs/digest.png) | ![](docs/widget.png) |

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

[`.github/workflows/android.yml`](.github/workflows/android.yml) builds the APK, runs the unit tests, and then drives the release build on an Android 14 emulator with Solana Mobile's **FakeWallet** ([`scripts/e2e.py`](scripts/e2e.py)): scan four receipts, open a company, quote in USDC and SKR, connect over MWA, sign the swap, preview the digest, pin the widget and spot a product from a photo. Every step is checked on screen and screenshotted.

## Limits, honestly

- xStocks are tokenized shares issued by Backed; they are not offered to US persons. Spotted shows prices and builds swaps; it is not investment advice.
- The shadow portfolio buys at the daily close of the xStock on CoinGecko, which tracks but is not identical to the listed share.
- The brand map covers the 56 companies that have an xStock on Solana. Money spent elsewhere is shown as "went to companies without a tokenized stock yet".
- OCR on crumpled or faded receipts will miss lines; the reprint shows exactly what was read.

## Credits

Market data: [CoinGecko API](https://www.coingecko.com/en/api) and [GeckoTerminal](https://www.geckoterminal.com). Swaps: [Jupiter](https://jup.ag). Tokenized stocks: [xStocks](https://xstocks.com). Wallet: [Seeker Connect / Mobile Wallet Adapter](https://docs.solanamobile.com). Barcodes: [Open Food Facts](https://world.openfoodfacts.org) (ODbL). Text and barcode recognition: Google ML Kit. Fonts: Schibsted Grotesk and Martian Mono (SIL OFL). Company names and brands belong to their owners; Spotted is not affiliated with any of them.

MIT licensed.
