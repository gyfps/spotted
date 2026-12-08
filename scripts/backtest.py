"""The idea, measured: buy the same $52.07 Walmart basket every week for a year, and also buy, on paper,
the same dollars of the companies that got them. Uses only data/market.json (CoinGecko daily closes).

    python3 scripts/backtest.py
"""
import datetime
import json

m = json.load(open('data/market.json'))
# Who got the money in the sample Walmart receipt, as Spotted splits it.
basket = {'WMT': 11.39, 'KO': 7.98, 'PEP': 5.76, 'PG': 26.94}
n = len(m['c']['KO']['h'])
start = datetime.date.fromisoformat(m['start'])


def close(t, i):
    h = m['c'][t]['h']
    while i >= 0:
        if h[i] is not None:
            return h[i]
        i -= 1
    return None


spent = {t: 0.0 for t in basket}
shares = {t: 0.0 for t in basket}
weeks = 0
for w in range(52):
    i = n - 1 - 7 * (51 - w)
    weeks += 1
    for t, usd in basket.items():
        p = close(t, i)
        if p:  # the xStock may not have traded yet that week
            spent[t] += usd
            shares[t] += usd / p

total_spent = sum(spent.values())
total_value = sum(shares[t] * m['c'][t]['p'] for t in basket)
print(f"{weeks} weekly Walmart runs, {start + datetime.timedelta(days=n - 1 - 7 * 51)} to {start + datetime.timedelta(days=n - 1)}")
print(f"spent at listed companies: ${total_spent:,.2f}")
print(f"the same dollars as their stock today: ${total_value:,.2f} ({(total_value / total_spent - 1) * 100:+.1f}%)")
for t in basket:
    v = shares[t] * m['c'][t]['p']
    print(f"  {t:4} spent ${spent[t]:8,.2f}  now ${v:8,.2f}  {(v / spent[t] - 1) * 100:+6.1f}%")
print(f"prices: CoinGecko API, data/market.json updated {m['updated'][:10]}")
