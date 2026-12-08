package app.spotted.core

/** Subscriptions people pay every month to companies with a tokenized stock on Solana. Typical US prices, editable in the app. */
data class SubPreset(val name: String, val t: String, val monthly: Double)

val SUBSCRIPTIONS = listOf(
    SubPreset("Netflix", "NFLX", 17.99),
    SubPreset("YouTube Premium", "GOOGL", 13.99),
    SubPreset("Google One", "GOOGL", 1.99),
    SubPreset("iCloud+", "AAPL", 2.99),
    SubPreset("Apple Music", "AAPL", 10.99),
    SubPreset("Apple One", "AAPL", 19.95),
    SubPreset("Amazon Prime", "AMZN", 14.99),
    SubPreset("Xbox Game Pass", "MSFT", 19.99),
    SubPreset("Microsoft 365", "MSFT", 9.99),
    SubPreset("LinkedIn Premium", "MSFT", 39.99),
    SubPreset("Uber One", "UBER", 9.99),
    SubPreset("Claude Pro", "ANTH", 20.00),
    SubPreset("Adobe Creative Cloud", "ADBE", 59.99),
    SubPreset("Peacock", "CMCSA", 10.99),
    SubPreset("Xfinity Internet", "CMCSA", 70.00),
    SubPreset("Starlink", "SPCX", 120.00),
    SubPreset("Roblox Premium", "RBLX", 9.99),
    SubPreset("Evernote", "BSPN", 14.99),
    SubPreset("Tesla Connectivity", "TSLA", 9.99),
    SubPreset("Robinhood Gold", "HOOD", 5.00),
    SubPreset("Coinbase One", "COIN", 29.99),
    SubPreset("Spotify Premium", "SPOT", 11.99),
    SubPreset("Disney+", "DIS", 15.99),
    SubPreset("Hulu", "DIS", 9.99),
    SubPreset("DashPass", "DASH", 9.99),
    SubPreset("Costco membership", "COST", 5.42),
    SubPreset("Shopify", "SHOP", 39.00),
)
