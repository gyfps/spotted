// Builds the market data Spotted reads, from the CoinGecko API (and its
// GeckoTerminal onchain API for Solana liquidity).
//
//   node scripts/build-data.mjs
//
// Inputs:  data/brands.json (hand-curated brand -> company -> xStock map)
// Outputs: data/market.json                     (fetched by the app at runtime)
//          app/src/main/assets/companies.json   (bundled in the APK: brands + mints + logos)
//          app/src/main/assets/market.json      (bundled snapshot, so the app works offline)
//
// COINGECKO_API_KEY (optional, Pro or Demo) switches to the keyed API. Without it the keyless
// public API is used, paced to stay inside its rate limit. No key ever ships in the app.

import { readFile, writeFile, mkdir } from 'node:fs/promises';

// A local .env (see .env.example) is read if present.
try {
  for (const line of (await readFile('.env', 'utf8')).split('\n')) {
    const m = line.match(/^\s*([A-Z_]+)\s*=\s*(.*?)\s*$/);
    if (m && !process.env[m[1]]) process.env[m[1]] = m[2];
  }
} catch {}
const KEY = (process.env.COINGECKO_API_KEY || '').trim();
const GT = 'https://api.geckoterminal.com/api/v2';
// The key may be a paid (Pro) or a free (Demo) one: ask /ping on each and keep the one that answers.
async function pickPlan() {
  const plans = [
    { name: 'pro', base: 'https://pro-api.coingecko.com/api/v3', header: 'x-cg-pro-api-key', pace: 300 },
    { name: 'demo', base: 'https://api.coingecko.com/api/v3', header: 'x-cg-demo-api-key', pace: 2200 },
  ];
  if (KEY) {
    for (const p of plans) {
      const r = await fetch(`${p.base}/ping`, { headers: { [p.header]: KEY } }).catch(() => null);
      if (r?.ok) return p;
    }
    console.warn('COINGECKO_API_KEY was not accepted by the Pro or Demo API; using the keyless API');
  }
  return { name: 'keyless', base: 'https://api.coingecko.com/api/v3', header: null, pace: 6500 };
}
const PLAN = await pickPlan();
const CG = PLAN.base;
const PACE = PLAN.pace;
console.log(`CoinGecko API: ${PLAN.name}`);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function get(url, { tries = 6, headers = {} } = {}) {
  for (let i = 0; i < tries; i++) {
    const res = await fetch(url, {
      headers: { accept: 'application/json', ...(PLAN.header && url.startsWith(CG) ? { [PLAN.header]: KEY } : {}), ...headers },
    }).catch((e) => ({ ok: false, status: 0, err: e }));
    if (res.ok) return res.json();
    // A 400/404 is an answer (no route, unknown id), not a hiccup: retrying will not change it.
    if (res.status === 400 || res.status === 404) throw new Error(`${res.status} ${url.slice(0, 90)}`);
    const wait = res.status === 429 ? 30_000 * (i + 1) : 3_000 * (i + 1);
    console.warn(`  ${res.status} ${url.replace(CG, '').slice(0, 90)} - retry in ${wait / 1000}s`);
    await sleep(wait);
  }
  throw new Error(`failed: ${url}`);
}

const round = (x, sig = 5) => (x == null || !isFinite(x) ? null : Number(x.toPrecision(sig)));

const brands = JSON.parse(await readFile('data/brands.json', 'utf8'));
const cands = (c) => (Array.isArray(c.cg) ? c.cg : [c.cg]);
const ids = [...new Set(brands.companies.flatMap(cands))];

console.log('markets…');
const markets = await get(`${CG}/coins/markets?vs_currency=usd&ids=${ids.join(',')}&per_page=250&price_change_percentage=24h,7d,30d,1y`);
const byId = Object.fromEntries(markets.map((m) => [m.id, m]));
await sleep(PACE);

console.log('platforms…');
const list = await get(`${CG}/coins/list?include_platform=true`);
const mintOf = Object.fromEntries(list.filter((c) => ids.includes(c.id)).map((c) => [c.id, c.platforms?.solana || '']));
await sleep(PACE);

const companies = [];
const issuerOf = (id) => (/xstock/.test(id) ? 'xStocks' : /ondo/.test(id) ? 'Ondo Global Markets' : /backpack/.test(id) ? 'Backpack' : 'tokenized');
for (const c of brands.companies) {
  const id = cands(c).find((i) => byId[i] && mintOf[i]);
  if (!id) { console.warn(`! skip ${c.t}: none of ${cands(c).join(', ')} is listed with a Solana mint`); continue; }
  const m = byId[id];
  const sym = /xstock/.test(id) ? m.symbol.toUpperCase().replace(/X$/, 'x') : m.symbol.toUpperCase();
  companies.push({ ...c, cg: id, mint: mintOf[id], img: m.image, sym, iss: issuerOf(id) });
}
console.log(`${companies.length}/${brands.companies.length} companies resolved`);

// Solana liquidity and onchain volume, 30 tokens per call.
console.log('onchain liquidity…');
const onchain = {};
for (let i = 0; i < companies.length; i += 30) {
  const chunk = companies.slice(i, i + 30);
  const j = await get(`${GT}/networks/solana/tokens/multi/${chunk.map((c) => c.mint).join(',')}?include=top_pools`);
  const pools = Object.fromEntries((j.included || []).filter((x) => x.type === 'pool').map((x) => [x.id, x]));
  for (const t of j.data || []) {
    const a = t.attributes;
    const top = pools[t.relationships?.top_pools?.data?.[0]?.id];
    onchain[a.address] = {
      dec: Number(a.decimals) || null,
      liq: Number(a.total_reserve_in_usd) || 0, vol: Number(a.volume_usd?.h24) || 0, px: Number(a.price_usd) || null,
      pool: top?.attributes?.address || null, dex: top?.relationships?.dex?.data?.id || null,
    };
  }
  await sleep(2500);
}

// One year of daily closes per company, aligned on a shared start day.
console.log('history…');
const DAY = 86400_000;
const today = Math.floor(Date.now() / DAY);
const start = today - 365;
const market = { updated: new Date().toISOString(), source: 'CoinGecko API', start: new Date(start * DAY).toISOString().slice(0, 10), c: {} };
// Yesterday's file already holds most of the year: reuse it, top it up with the last 7 days of hourly
// prices that /coins/markets returns (sparkline), and fetch a full year only for companies without one.
// That keeps the daily job to a few calls on the keyless API.
let prev = null;
try { prev = JSON.parse(await readFile('data/market.json', 'utf8')); } catch {}
const prevStart = prev?.start ? Math.floor(Date.parse(prev.start) / DAY) : null;
const spark = {};
try {
  for (let i = 0; i < ids.length; i += 100) {
    const chunk = ids.slice(i, i + 100);
    const rows = await get(`${CG}/coins/markets?vs_currency=usd&ids=${chunk.join(',')}&per_page=250&sparkline=true`);
    for (const r of rows) spark[r.id] = r.sparkline_in_7d?.price || [];
    await sleep(PACE);
  }
} catch (e) { console.warn('! sparkline', e.message); }
const FULL = process.env.FULL_HISTORY === '1';
for (const c of companies) {
  const m = byId[c.cg];
  let h = [];
  const old = !FULL && prev?.c?.[c.t]?.h && prev.c[c.t].h.some((x) => x != null) && prevStart != null ? prev.c[c.t].h : null;
  const sp = spark[c.cg] || [];
  if (old && sp.length && today - prevStart - (old.length - 1) <= 6) {
    // Shift yesterday's series onto today's window, then fill the newest days from the sparkline.
    const byDay = new Map();
    old.forEach((v, i) => { if (v != null) byDay.set(prevStart + i, v); });
    const step = (7 * DAY) / sp.length, t0 = Date.now() - 7 * DAY;
    sp.forEach((p, i) => byDay.set(Math.floor((t0 + i * step) / DAY), p));
    let last = null;
    for (let d = start; d <= today; d++) { if (byDay.has(d)) last = byDay.get(d); h.push(last == null ? null : round(last)); }
  } else try {
    const j = await get(`${CG}/coins/${c.cg}/market_chart?vs_currency=usd&days=365&interval=daily`);
    const byDay = new Map();
    for (const [t, p] of j.prices || []) byDay.set(Math.floor(t / DAY), p);
    let last = null;
    for (let d = start; d <= today; d++) {
      if (byDay.has(d)) last = byDay.get(d);
      h.push(last == null ? null : round(last));
    }
    process.stdout.write(`(full ${c.t})`);
    await sleep(PACE);
  } catch (e) {
    console.warn(`! history ${c.t}: ${e.message}`);
  }
  // Thin xStock pools print the odd wild close (Visa at 3.5x for a day). Replace any close more than 30% away
  // from the median of the week around it with that median, so the shadow portfolio never buys at a misprint.
  const fixed = h.map((v, i) => {
    if (v == null) return v;
    const win = h.slice(Math.max(0, i - 3), i + 4).filter((x) => x != null).sort((a, b) => a - b);
    const med = win[Math.floor(win.length / 2)];
    return Math.abs(v / med - 1) > 0.3 ? round(med) : v;
  });
  const nFixed = fixed.filter((v, i) => v !== h[i]).length;
  if (nFixed) console.log(`  ${c.t}: smoothed ${nFixed} misprinted closes`);
  h = fixed;
  const oc = onchain[c.mint] || {};
  market.c[c.t] = {
    p: round(m.current_price),
    ch: round(m.price_change_percentage_24h_in_currency ?? m.price_change_percentage_24h, 3),
    ch7: round(m.price_change_percentage_7d_in_currency, 3),
    ch30: round(m.price_change_percentage_30d_in_currency, 3),
    mc: Math.round(m.market_cap || 0),
    v: Math.round(m.total_volume || 0),
    liq: Math.round(oc.liq || 0),
    pool: oc.pool || undefined,
    dex: oc.dex || undefined,
    h,
  };
  process.stdout.write('.');
}
console.log();

// Currency conversion (receipts in EUR/GBP) and the SKR price, also from CoinGecko.
try {
  const r = (await get(`${CG}/exchange_rates`)).rates;
  market.fx = { eur: round(r.usd.value / r.eur.value, 5), gbp: round(r.usd.value / r.gbp.value, 5) };
  await sleep(PACE);
  const sp = await get(`${CG}/simple/price?ids=seeker,solana&vs_currencies=usd`);
  market.skr = round(sp.seeker?.usd, 4);
  market.sol = round(sp.solana?.usd, 5);
} catch (e) { console.warn('! fx/skr', e.message); }

// The fair-price check, measured for every company: what a $10 USDC buy through Jupiter pays per token,
// against CoinGecko's price at the same moment.
console.log('fair price…');
const USDC = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
for (const c of companies) {
  try {
    const q = await get(`https://lite-api.jup.ag/swap/v1/quote?inputMint=${USDC}&outputMint=${c.mint}&amount=10000000&slippageBps=100&restrictIntermediateTokens=true`, { tries: 2 });
    const got = Number(q.outAmount) / 10 ** (onchain[c.mint]?.dec ?? 8);
    const ref = market.c[c.t]?.p;
    if (got > 0 && ref) market.c[c.t].prem = round((10 / got / ref - 1) * 100, 3);
  } catch (e) { console.warn(`! quote ${c.t}: ${e.message}`); }
  await sleep(1100);
}
const prem = Object.values(market.c).map((q) => q.prem).filter((x) => x != null);
market.fair = { n: prem.length, over15: prem.filter((x) => x > 1.5).length, median: round(prem.sort((a, b) => a - b)[Math.floor(prem.length / 2)], 3) };
console.log('fair price', market.fair);

const assets = 'app/src/main/assets';
await mkdir(assets, { recursive: true });
const json = JSON.stringify(market);
await writeFile('data/market.json', json);
await writeFile(`${assets}/market.json`, json);
await writeFile(`${assets}/companies.json`, JSON.stringify({ companies: companies.map(({ t, name, short, cg, color, kind, terms, mint, img, sym, iss }) => ({ t, name, short, cg, color, kind, terms, mint, img, sym, iss, dec: onchain[mint]?.dec ?? 8 })) }));
console.log(`wrote market.json (${(json.length / 1024).toFixed(0)} KB) and companies.json`);
