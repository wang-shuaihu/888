"""Resolve and verify representative constituent baskets via Eastmoney public quotes."""
import json
import urllib.request

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"


def get_json(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=15) as resp:
        return json.loads(resp.read().decode("utf-8"))


def ulist(secids):
    url = (
        "https://push2.eastmoney.com/api/qt/ulist.np/get?fltt=2&invt=2&secids="
        + ",".join(secids)
        + "&fields=f12,f13,f14,f2,f3,f6"
    )
    data = get_json(url).get("data")
    return data["diff"] if data and data.get("diff") else []


def resolve_us(tickers):
    candidates = [f"{m}.{t}" for t in tickers for m in (105, 106, 107)]
    rows = ulist(candidates)
    return {r["f12"]: {"secid": f'{r["f13"]}.{r["f12"]}', "name": r["f14"]} for r in rows}


def verify_hk(codes):
    secids = [f"116.{c}" for c in codes]
    rows = ulist(secids)
    return {r["f12"]: {"secid": f'{r["f13"]}.{r["f12"]}', "name": r["f14"]} for r in rows}


US_SECTORS = {
    "XLK": ["AAPL", "MSFT", "NVDA", "AVGO", "ORCL"],
    "XLC": ["GOOGL", "META", "NFLX", "DIS", "TMUS"],
    "XLY": ["AMZN", "TSLA", "HD", "MCD", "NKE"],
    "XLP": ["PG", "KO", "PEP", "WMT", "COST"],
    "XLE": ["XOM", "CVX", "COP", "SLB", "EOG"],
    "XLF": ["JPM", "GS", "BAC", "MS", "V", "BRK.B"],
    "XLV": ["UNH", "JNJ", "LLY", "ABBV", "PFE"],
    "XLI": ["CAT", "GE", "BA", "HON", "UNP"],
    "XLB": ["LIN", "APD", "FCX", "NEM", "DOW"],
    "XLU": ["NEE", "DUK", "SO", "AEP", "EXC"],
    "XLRE": ["AMT", "PLD", "O", "SPG", "EQIX"],
    "XBI": ["AMGN", "GILD", "BIIB", "REGN", "VRTX"],
    "XRT": ["WMT", "COST", "TGT", "LOW", "HD"],
    "KWEB": ["BABA", "PDD", "JD", "NTES", "BIDU"],
    "ARKK": ["TSLA", "ROKU", "SQ", "SHOP", "CRSP"],
    "SMH": ["NVDA", "AVGO", "AMD", "TSM", "QCOM", "INTC"],
}

HK_SECTORS = {
    "HSF": ["00005", "02318", "01299", "00939", "01398"],
    "HSU": ["00002", "00003", "00006", "00823", "00008"],
    "HSP": ["00016", "00001", "01113", "00823", "02007"],
    "HSIT": ["00700", "09988", "03690", "09618", "01810"],
    "HSCICH": ["02269", "01177", "06160", "01093", "00867"],
    "HSTECH": ["00700", "09988", "03690", "09888", "09999"],
    "HSSII": ["01347", "00981", "02382", "01810", "00285"],
    "HSIII": ["00700", "09988", "03690", "01024", "09618"],
    "HSHKBIO": ["06160", "02269", "01801", "09926", "01177"],
    "HSSCF": ["02318", "00939", "01398", "01299", "03968"],
    "HSSCITI": ["00700", "09988", "03690", "01810", "09868"],
    "HSSCCD": ["09988", "03690", "02015", "09868", "02331", "06862"],
    "HSC": ["00700", "09988", "02318", "00005", "01810"],
}

if __name__ == "__main__":
    all_us = sorted({t for v in US_SECTORS.values() for t in v})
    us_map = resolve_us(all_us)
    hk_map = verify_hk(sorted({c for v in HK_SECTORS.values() for c in v}))

    out = {
        "us": {k: [us_map[t]["secid"] for t in v if t in us_map] for k, v in US_SECTORS.items()},
        "hk": {k: [hk_map[c]["secid"] for c in v if c in hk_map] for k, v in HK_SECTORS.items()},
        "us_names": {us_map[t]["secid"]: us_map[t]["name"] for t in us_map},
        "hk_names": {hk_map[c]["secid"]: hk_map[c]["name"] for c in hk_map},
    }
    print("US resolved:", len(us_map), "/", len(all_us))
    print("US missing:", [t for t in all_us if t not in us_map])
    print("HK resolved:", len(hk_map), "/", len(sorted({c for v in HK_SECTORS.values() for c in v})))
    print("HK sample:", list(out["us_names"].items())[:5])
    with open("baskets.json", "w", encoding="utf-8") as f:
        json.dump(out, f, ensure_ascii=False, indent=2)
