# Spotted, Solana dApp Store listing

- App name: Spotted
- Package name: app.spotted.seeker
- Short description (max 50): Turn what you buy into what you own.
- Category: Finance
- Website: https://gyfps.github.io/spotted
- Privacy policy: https://gyfps.github.io/spotted/privacy.html
- Terms of use: https://gyfps.github.io/spotted/terms.html
- Source: https://github.com/gyfps/spotted
- APK: https://github.com/gyfps/spotted/releases/latest/download/spotted.apk
- Digital Asset Links: https://gyfps.github.io/.well-known/assetlinks.json

## Long description

Every receipt is a list of companies you pay. Spotted shows you who they are, what that money would be worth as their stock, and lets you own a slice of them on Solana.

- Scan a receipt with the camera, share a screenshot of an e-mailed one, or try a sample. Text is read on the phone and never uploaded.
- See who got your money: the store, the brands on each line (Coke Zero → Coca-Cola, Tide → P&G, Ozempic → Novo Nordisk) and the card network.
- Your shadow portfolio: every dollar bought, on paper, as that company's stock on the day you spent it, priced today.
- Own a slice: buy the company's tokenized stock (xStocks, Backpack or Ondo) with USDC, SOL or SKR through Jupiter, signed in your wallet. A fair-price check compares the route with CoinGecko's price before you sign.
- Spot products by barcode or label, keep a home-screen widget, and get a Sunday digest.
- Seeker Genesis Token holders pay with SKR by default.

Data provided by CoinGecko. xStocks are not offered to US persons. Not investment advice.

## Assets

- icon-512.png (512×512, solid background)
- banner-1200x600.png
- screenshots/ (1080×2400, from the release build on an emulator)

## Steps only the owner can do

1. Create a publisher wallet and fund it with a little SOL.
2. Sign up at https://publish.solanamobile.com, create the publisher profile and finish KYC.
3. Add the dApp with the details above and approve the App NFT mint.
4. New version: upload `spotted.apk` from the latest release, paste the release notes, approve each signing request.

Before a store release, sign with your own key (`SPOTTED_KEYSTORE`, see app/build.gradle.kts) and update the fingerprint in assetlinks.json; the key in this repo is a public demo key.
