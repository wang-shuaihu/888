(function () {
  'use strict';

  const CFG = window.SECTOR_CONFIG;
  const DISCLAIMER_TEXT = '免责声明：以上内容基于公开数据和量化分析，仅供参考，不构成投资建议。市场有风险，投资需谨慎。任何投资决策应结合个人风险承受能力、资金状况和投资目标独立判断，必要时咨询持牌专业机构。过往表现不预示未来收益。';
  const STORE_KEY = 'sector_radar_v1';
  const BLOCK_CONCEPT = /昨日|连板|融资融券|深股通|沪股通|机构重仓|基金重仓|社保|QFII|转融券|标普|富时|MSCI|AH股|创业板综|科创板次新|次新股|破净|高送转|预盈|预增|年报|季报|中报|送转|十大流通股东|股权激励|回购增持|举牌|参股|新股|解禁/;
  const MKT_NAME = { cn: 'A股', hk: '港股', us: '美股' };

  const state = {
    tab: 'all', sub: 'all', sort: 'score', nav: 'rank', onlyStar: false,
    settings: { threshold: 75, interval: 60, limit: 40 },
    sectors: [], marketState: {}, alerts: [], stars: {},
    klineCache: {}, lastFetch: 0, loading: false, timer: null, clockTimer: null,
    err: '', detailCode: null
  };

  // ---------- utils ----------
  function clamp(x, a, b) { return Math.max(a, Math.min(b, x)); }
  function num(v) { return typeof v === 'number' && isFinite(v) ? v : 0; }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function fmtPct(v) { return (v > 0 ? '+' : '') + num(v).toFixed(2) + '%'; }
  function fmtMoney(v) {
    const a = Math.abs(num(v));
    if (a >= 1e8) return (v / 1e8).toFixed(2) + '亿';
    if (a >= 1e4) return (v / 1e4).toFixed(1) + '万';
    return a.toFixed(0);
  }
  function median(arr) {
    if (!arr.length) return 0;
    const s = arr.slice().sort(function (a, b) { return a - b; });
    const m = Math.floor(s.length / 2);
    return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
  }
  function bjDate() { return new Date(Date.now() + 8 * 3600 * 1000); }
  function bjClock() {
    const d = bjDate();
    const p = function (n) { return String(n).padStart(2, '0'); };
    return p(d.getUTCMonth() + 1) + '-' + p(d.getUTCDate()) + ' ' + p(d.getUTCHours()) + ':' + p(d.getUTCMinutes());
  }
  function bjDateStr() {
    const d = bjDate();
    return d.getUTCFullYear() + '-' + String(d.getUTCMonth() + 1).padStart(2, '0') + '-' + String(d.getUTCDate()).padStart(2, '0');
  }
  function toast(msg) {
    const el = document.getElementById('toast');
    el.textContent = msg; el.classList.add('show');
    clearTimeout(toast._t);
    toast._t = setTimeout(function () { el.classList.remove('show'); }, 2600);
  }
  function loadStore() {
    try {
      const raw = localStorage.getItem(STORE_KEY);
      if (!raw) return;
      const d = JSON.parse(raw);
      if (d.settings) Object.assign(state.settings, d.settings);
      if (d.stars) state.stars = d.stars;
      if (d.alerts) state.alerts = d.alerts;
    } catch (e) { /* ignore */ }
  }
  function saveStore() {
    try {
      localStorage.setItem(STORE_KEY, JSON.stringify({
        settings: state.settings, stars: state.stars, alerts: state.alerts.slice(0, 40)
      }));
    } catch (e) { /* ignore */ }
  }

  // ---------- HTTP: NativeBridge (Android) or local proxy (browser) ----------
  let cbSeq = 1;
  const pending = new Map();
  window.__bridgeCb = function (id, text) {
    const p = pending.get(id); if (!p) return;
    pending.delete(id);
    try { p.resolve(JSON.parse(text)); } catch (e) { p.reject(new Error('JSON解析失败')); }
  };
  window.__bridgeErr = function (id, msg) {
    const p = pending.get(id); if (!p) return;
    pending.delete(id); p.reject(new Error(msg || '网络请求失败'));
  };
  const QUOTE_HOSTS = ['push2.eastmoney.com', '1.push2.eastmoney.com', '82.push2.eastmoney.com'];
  const HIS_HOSTS = ['push2his.eastmoney.com', '82.push2his.eastmoney.com', '1.push2his.eastmoney.com', '82.push2.eastmoney.com'];
  let hostCursor = 0;
  function apiUrls(template, hosts, query) {
    const order = hosts.map(function (_, i) { return hosts[(hostCursor + i) % hosts.length]; });
    return order.map(function (h) { return template.replace('{host}', h) + query; });
  }
  function rawGetOne(url) {
    if (window.NativeBridge && window.NativeBridge.request) {
      return new Promise(function (resolve, reject) {
        const id = 'c' + (cbSeq++);
        pending.set(id, { resolve: resolve, reject: reject });
        setTimeout(function () {
          if (pending.has(id)) { pending.delete(id); reject(new Error('请求超时')); }
        }, 16000);
        window.NativeBridge.request(url, id);
      });
    }
    return fetch('/proxy?url=' + encodeURIComponent(url)).then(function (r) {
      if (!r.ok) throw new Error('HTTP ' + r.status);
      return r.json();
    });
  }
  function httpGet(urls) {
    const list = Array.isArray(urls) ? urls : [urls];
    hostCursor = (hostCursor + 1) % 3;
    let chain = Promise.reject(new Error('无可用行情节点'));
    list.forEach(function (u) { chain = chain.catch(function () { return rawGetOne(u); }); });
    return chain.catch(function (e1) {
      return new Promise(function (r) { setTimeout(r, 400); }).then(function () {
        let again = Promise.reject(e1);
        list.forEach(function (u) { again = again.catch(function () { return rawGetOne(u); }); });
        return again;
      });
    });
  }

  // ---------- Eastmoney API ----------
  function qClist(fs, fields) {
    const query = '?pn=1&pz=100&po=1&np=1&fltt=2&invt=2&fid=f3&fs=' + encodeURIComponent(fs) + '&fields=' + fields;
    const first = apiUrls(CFG.api.clist, QUOTE_HOSTS, query);
    return httpGet(first).then(function (j) {
      if (!j || !j.data || !j.data.diff) return [];
      const total = Math.min(num(j.data.total), 800);
      const pages = Math.min(8, Math.ceil(total / 100));
      const rows = Array.isArray(j.data.diff) ? j.data.diff : Object.keys(j.data.diff).map(function (k) { return j.data.diff[k]; });
      if (pages <= 1) return rows;
      let chain = Promise.resolve(rows);
      for (let p = 2; p <= pages; p++) {
        chain = chain.then(function (acc) {
          const url = apiUrls(CFG.api.clist, QUOTE_HOSTS, '?pn=' + p + '&pz=100&po=1&np=1&fltt=2&invt=2&fid=f3&fs=' + encodeURIComponent(fs) + '&fields=' + fields);
          return httpGet(url).then(function (x) {
            if (!x || !x.data || !x.data.diff) return acc;
            const part = Array.isArray(x.data.diff) ? x.data.diff : Object.keys(x.data.diff).map(function (k) { return x.data.diff[k]; });
            return acc.concat(part);
          }).catch(function () { return acc; });
        });
      }
      return chain;
    });
  }
  function qUlist(secids, fields) {
    const chunks = [];
    for (let i = 0; i < secids.length; i += 50) chunks.push(secids.slice(i, i + 50));
    let chain = Promise.resolve([]);
    chunks.forEach(function (chunk) {
      chain = chain.then(function (acc) {
        const url = apiUrls(CFG.api.ulist, QUOTE_HOSTS, '?fltt=2&invt=2&secids=' + chunk.join(',') + '&fields=' + fields);
        return httpGet(url).then(function (j) {
          if (!j || !j.data || !j.data.diff) return acc;
          const part = Array.isArray(j.data.diff) ? j.data.diff : Object.keys(j.data.diff).map(function (k) { return j.data.diff[k]; });
          return acc.concat(part);
        }).catch(function () { return acc; });
      });
    });
    return chain;
  }
  function qKline(secid) {
    const hit = state.klineCache[secid];
    if (hit && Date.now() - hit.t < 300000) return Promise.resolve(hit.v);
    const url = apiUrls(CFG.api.kline, HIS_HOSTS, '?secid=' + secid +
      '&fields1=f1,f2,f3,f4,f5,f6&fields2=f51,f52,f53,f54,f55,f56,f57,f58&klt=101&fqt=0&end=20500101&lmt=65');
    return httpGet(url).then(function (j) {
      const lines = j && j.data && j.data.klines ? j.data.klines : [];
      const bars = lines.map(function (s) {
        const p = s.split(',');
        return { d: p[0], o: +p[1], c: +p[2], h: +p[3], l: +p[4], v: +p[5], a: +p[6] };
      });
      state.klineCache[secid] = { t: Date.now(), v: bars };
      return bars;
    }).catch(function () { return hit ? hit.v : []; });
  }
  function mapConcurrent(items, limit, fn) {
    return new Promise(function (resolve) {
      const out = new Array(items.length);
      let idx = 0, active = 0, done = 0;
      function next() {
        if (idx >= items.length && done === items.length) return resolve(out);
        while (active < limit && idx < items.length) {
          (function (i) {
            active++; idx++;
            Promise.resolve(fn(items[i], i)).then(function (r) {
              out[i] = r;
            }).catch(function () { out[i] = null; }).then(function () {
              active--; done++; next();
            });
          })(idx);
        }
      }
      next();
    });
  }

  // ---------- Trading session (Beijing time) ----------
  function isUSDST(d) {
    const y = d.getUTCFullYear(), m = d.getUTCMonth();
    if (m < 2 || m > 10) return false;
    function nthSun(year, month, n) {
      const first = new Date(Date.UTC(year, month, 1));
      return 1 + ((7 - first.getUTCDay()) % 7) + (n - 1) * 7;
    }
    if (m === 2) return d.getUTCDate() >= nthSun(y, 2, 2);
    if (m === 10) return d.getUTCDate() < nthSun(y, 10, 1);
    return true;
  }
  function sessionOf(market) {
    const d = bjDate();
    const dow = d.getUTCDay(), mins = d.getUTCHours() * 60 + d.getUTCMinutes();
    const weekend = dow === 0 || dow === 6;
    if (market === 'cn') {
      if (weekend) return { open: false, progress: 1, label: '休市' };
      const open = (mins >= 570 && mins < 690) || (mins >= 780 && mins < 900);
      let elapsed = mins < 570 ? 0 : (mins < 690 ? mins - 570 : (mins < 780 ? 120 : Math.min(240, 120 + mins - 780)));
      return { open: open, progress: open ? clamp(elapsed / 240, .08, 1) : 1, label: open ? '交易中' : '休市' };
    }
    if (market === 'hk') {
      if (weekend) return { open: false, progress: 1, label: '休市' };
      const open = (mins >= 570 && mins < 720) || (mins >= 780 && mins < 960);
      let elapsed = mins < 570 ? 0 : (mins < 720 ? mins - 570 : (mins < 780 ? 150 : Math.min(330, 150 + mins - 780)));
      return { open: open, progress: open ? clamp(elapsed / 330, .08, 1) : 1, label: open ? '交易中' : '休市' };
    }
    // US: Beijing 21:30-04:00 winter / 22:30-05:00 summer; Saturday early hours belong to Friday session
    const dst = isUSDST(d);
    const start = dst ? 1350 : 1290, end = dst ? 300 : 240;
    const isFriNight = dow === 6 && mins < end;
    const isWeekdayNight = dow >= 1 && dow <= 5 && mins >= start;
    const isAfterMidnight = dow >= 2 && dow <= 6 && mins < end;
    const open = isFriNight || isWeekdayNight || isAfterMidnight;
    let elapsed = 0;
    if (isWeekdayNight) elapsed = Math.min(390, mins - start);
    else if (isFriNight || isAfterMidnight) elapsed = (dst ? 120 : 150) + mins;
    return { open: open, progress: open ? clamp(elapsed / 390, .08, 1) : 1, label: open ? '交易中' : '休市' };
  }

  // ---------- Scoring model (100 pts) ----------
  function scoreSector(raw, bars, sess) {
    const n = bars.length;
    const last = n ? bars[n - 1] : null;
    const prev5 = n > 5 ? bars[n - 6].c : (last ? last.c : 0);
    const prev20 = n > 20 ? bars[n - 21].c : (n ? bars[0].c : 0);
    const win20 = n ? bars.slice(-20) : [];
    const hi20 = win20.length ? Math.max.apply(null, win20.map(function (b) { return b.h; })) : 0;
    const lo20 = win20.length ? Math.min.apply(null, win20.map(function (b) { return b.l; })) : 0;
    const avg5Amount = n > 5 ? win20.slice(-6, -1).reduce(function (s, b) { return s + b.a; }, 0) / Math.min(5, win20.length - 1) : 0;
    const ret5 = prev5 ? (last.c / prev5 - 1) * 100 : 0;
    const ret20 = prev20 ? (last.c / prev20 - 1) * 100 : 0;
    const volRatio = avg5Amount > 0 && raw.amount > 0 ? raw.amount / (avg5Amount * sess.progress) : 1;
    const pos = hi20 > lo20 ? clamp((last.c - lo20) / (hi20 - lo20), 0, 1) : .5;
    const hasKline = n >= 6;

    // 1) Momentum 28
    const pctPart = clamp((raw.pct + 1) / 6, 0, 1) * 16;
    const ret5Part = clamp((ret5 + 2) / 12, 0, 1) * 12;
    const momentum = pctPart + ret5Part;

    // 2) Volume 22
    const volume = clamp((volRatio - .6) / 1.6, 0, 1) * 22;

    // 3) Breadth 20
    const breadth = clamp((raw.breadth - .25) / .65, 0, 1) * 20;

    // 4) Flow / resonance 18
    let flow = 0, flowNote = '';
    if (raw.market === 'cn') {
      flow = clamp((raw.netRatio + 2) / 12, 0, 1) * 18;
      flowNote = '主力净占比 ' + fmtPct(raw.netRatio) + '（净额 ' + fmtMoney(raw.netInflow) + '）';
    } else {
      const vr = clamp(volRatio / 1.6, 0, 1) * 9;
      const bp = clamp((raw.medianPct + 1) / 5, 0, 1) * 9;
      flow = vr + bp;
      flowNote = '量价共振代理（放量 ' + volRatio.toFixed(2) + '×，样本中位 ' + fmtPct(raw.medianPct) + '）';
    }

    // 5) Position / crowding 12
    let position = 0;
    if (pos >= .45 && pos <= .82) position = 12;
    else if (pos >= .22 && pos < .45) position = 9;
    else if (pos > .82 && pos <= .92) position = 7;
    else position = 4;
    const crowdPenalty = (ret20 > 25 ? 4 : 0) + (pos > .94 ? 3 : 0);
    position = clamp(position - crowdPenalty, 0, 12);

    const total = clamp(Math.round((momentum + volume + breadth + flow + position) * 10) / 10, 0, 100);
    const tier = total >= 78 ? 'strong' : (total >= 65 ? 'watch' : (total >= 50 ? 'observe' : 'weak'));
    const tierLabel = { strong: '强机会', watch: '关注', observe: '观察', weak: '偏弱' }[tier];

    const tags = [];
    const bigPct = raw.market === 'cn' ? 3 : 1.5;
    if (raw.pct >= bigPct) tags.push({ t: '日内领涨', c: 'good' });
    if (volRatio >= 1.5) tags.push({ t: '明显放量 ' + volRatio.toFixed(1) + '×', c: 'good' });
    if (raw.breadth >= .75) tags.push({ t: raw.market === 'cn' ? '个股普涨' : '样本普涨', c: 'good' });
    if (raw.market === 'cn' && raw.netRatio >= 5) tags.push({ t: '主力净流入', c: 'good' });
    if (pos >= .22 && pos <= .78 && ret20 < 12) tags.push({ t: '低位启动', c: '' });
    if (ret5 >= 4) tags.push({ t: '5日动能延续', c: '' });
    if (pos >= .93 || ret20 >= 25) tags.push({ t: '高位拥挤·防追高', c: 'risk' });
    if (raw.breadth < .35 && raw.pct > 0) tags.push({ t: '广度偏弱·或为少数拉动', c: 'risk' });
    if (!hasKline) tags.push({ t: '历史K线缺失·评分部分可用', c: 'risk' });

    const confirm = '确认标准：收盘涨幅维持 ' + (raw.market === 'cn' ? '≥2%' : '≥1%') +
      '、量能不低于近5日均量 ' + (sess.progress < 1 ? '（按已交易时长折算）' : '') +
      '、' + (raw.market === 'cn' ? '板块上涨家数占比 >55%' : '代表样本上涨占比 >60%') +
      (raw.market === 'cn' ? '，且主力净占比不转负' : '，且量价保持同向') + '。';
    const invalid = '失效条件：跌破当日开盘/昨日收盘，或量能回落至 1.0× 以下、上涨占比快速掉到 40% 以下；' +
      '高位拥挤信号出现时不宜追涨，需等待回踩确认。';

    return {
      key: raw.market + ':' + raw.code,
      market: raw.market, code: raw.code, name: raw.name, secid: raw.secid,
      kind: raw.kind, pct: raw.pct, amount: raw.amount, price: raw.price,
      netInflow: raw.netInflow, netRatio: raw.netRatio,
      upCount: raw.upCount, downCount: raw.downCount,
      breadth: raw.breadth, medianPct: raw.medianPct,
      leader: raw.leader, leaderPct: raw.leaderPct,
      secondLeader: raw.secondLeader, secondLeaderPct: raw.secondLeaderPct,
      samples: raw.samples || [],
      score: total, tier: tier, tierLabel: tierLabel, tags: tags,
      ret5: ret5, ret20: ret20, volRatio: volRatio, pos: pos,
      avg5Amount: avg5Amount, confirm: confirm, invalid: invalid,
      flowNote: flowNote, sessOpen: sess.open, hasKline: hasKline,
      dims: [
        { k: '动量', v: momentum, m: 28, note: '当日 ' + fmtPct(raw.pct) + '，近5日 ' + fmtPct(ret5) },
        { k: '量能', v: volume, m: 22, note: '量比 ' + volRatio.toFixed(2) + '×（对比近5日均额）' },
        { k: '广度', v: breadth, m: 20, note: raw.market === 'cn' ? ('上涨 ' + raw.upCount + ' / 下跌 ' + raw.downCount) : ('代表样本上涨占比 ' + Math.round(raw.breadth * 100) + '%') },
        { k: raw.market === 'cn' ? '资金' : '共振', v: flow, m: 18, note: flowNote },
        { k: '位置', v: position, m: 12, note: '20日区间分位 ' + Math.round(pos * 100) + '%' + (crowdPenalty ? '（含拥挤扣分）' : '') }
      ],
      spark: n ? bars.slice(-12).map(function (b) { return b.c; }) : []
    };
  }

  // ---------- Data aggregation ----------
  function buildCandidates() {
    const cnFields = 'f12,f14,f2,f3,f6,f62,f104,f105,f128,f136,f184,f207,f222';
    const hkUsFields = 'f12,f13,f14,f2,f3,f5,f6,f15,f16,f17,f18';
    const hkSecids = CFG.hk.map(function (s) { return s.secid; });
    const usSecids = CFG.us.map(function (s) { return s.secid; });
    const hkStockIds = [].concat.apply([], CFG.hk.map(function (s) { return s.basket; }));
    const usStockIds = [].concat.apply([], CFG.us.map(function (s) { return s.basket; }));
    const allStockIds = Array.from(new Set(hkStockIds.concat(usStockIds)));

    return Promise.all([
      qClist('m:90+t:2', cnFields),
      qClist('m:90+t:3', cnFields),
      qUlist(hkSecids, hkUsFields),
      qUlist(usSecids, hkUsFields),
      qUlist(allStockIds, 'f12,f13,f14,f3')
    ]).then(function (res) {
      const ind = res[0], con = res[1], hkRows = res[2], usRows = res[3], stockRows = res[4];
      const stockMap = {};
      stockRows.forEach(function (r) { stockMap[r.f13 + '.' + r.f12] = { name: r.f14, pct: num(r.f3) }; });

      const cnPre = function (r) {
        const amt = num(r.f6), up = num(r.f104), down = num(r.f105), tot = up + down;
        return num(r.f3) * 3 + clamp(num(r.f184), -10, 30) * .6 + (tot ? up / tot : .5) * 20 + clamp(Math.log10(amt + 1) - 7, 0, 4) * 2;
      };
      const cleanCn = function (arr) {
        return arr.filter(function (r) {
          return r.f12 && r.f14 && typeof r.f3 === 'number' && typeof r.f6 === 'number' && num(r.f6) > 5e7;
        });
      };
      const indClean = cleanCn(ind), conClean = cleanCn(con).filter(function (r) { return !BLOCK_CONCEPT.test(r.f14); });
      const topInd = indClean.slice().sort(function (a, b) { return cnPre(b) - cnPre(a); }).slice(0, 24);
      const topCon = conClean.slice().sort(function (a, b) { return cnPre(b) - cnPre(a); }).slice(0, 14);

      const cnRaw = topInd.concat(topCon).map(function (r) {
        const up = num(r.f104), down = num(r.f105), tot = up + down;
        return {
          market: 'cn', kind: topInd.indexOf(r) >= 0 ? '行业' : '概念',
          code: r.f12, name: r.f14, secid: '90.' + r.f12,
          pct: num(r.f3), amount: num(r.f6), price: num(r.f2),
          netInflow: num(r.f62), netRatio: num(r.f184),
          upCount: up, downCount: down, breadth: tot ? up / tot : .5,
          leader: r.f128 || r.f207 || '-', leaderPct: num(r.f136 != null ? r.f136 : r.f222),
          secondLeader: r.f207 || '-', secondLeaderPct: num(r.f222)
        };
      });

      const bySecid = {};
      hkRows.concat(usRows).forEach(function (r) { bySecid[r.f13 + '.' + r.f12] = r; });
      function buildProxy(defs, market) {
        return defs.map(function (s) {
          const r = bySecid[s.secid] || {};
          const samples = s.basket.map(function (sid) {
            const q = stockMap[sid] || { name: CFG.basketNames[sid] || sid.split('.')[1], pct: 0 };
            return { secid: sid, name: q.name, pct: q.pct };
          }).filter(function (x) { return x.pct !== 0 || stockMap[x.secid]; });
          const up = samples.filter(function (x) { return x.pct > 0; }).length;
          const sorted = samples.slice().sort(function (a, b) { return b.pct - a.pct; });
          return {
            market: market, kind: market === 'hk' ? '恒生指数' : '行业ETF',
            code: s.code, name: s.name, secid: s.secid,
            pct: num(r.f3), amount: num(r.f6), price: num(r.f2),
            netInflow: 0, netRatio: 0,
            breadth: samples.length ? up / samples.length : .5,
            medianPct: median(samples.map(function (x) { return x.pct; })),
            leader: sorted.length ? sorted[0].name : '-',
            leaderPct: sorted.length ? sorted[0].pct : 0,
            secondLeader: sorted.length > 1 ? sorted[1].name : '-',
            secondLeaderPct: sorted.length > 1 ? sorted[1].pct : 0,
            samples: sorted
          };
        });
      }
      const hkRaw = buildProxy(CFG.hk, 'hk');
      const usRaw = buildProxy(CFG.us, 'us');

      // Market state from full breadth
      const marketState = {};
      const indUp = indClean.filter(function (r) { return num(r.f3) > 0; }).length;
      const indRatio = indClean.length ? indUp / indClean.length : 0;
      const topAmt = indClean.slice().sort(function (a, b) { return num(b.f6) - num(a.f6); }).slice(0, 10)
        .reduce(function (s, r) { return s + num(r.f6); }, 0);
      const allAmt = indClean.reduce(function (s, r) { return s + num(r.f6); }, 0);
      const conc = allAmt ? topAmt / allAmt : 0;
      marketState.cn = makeState(indRatio, conc, indClean.length, indUp, '行业板块');
      marketState.hk = makeState(hkRaw.filter(function (r) { return r.pct > 0; }).length / Math.max(1, hkRaw.length), 0, hkRaw.length, hkRaw.filter(function (r) { return r.pct > 0; }).length, '恒生行业指数');
      marketState.us = makeState(usRaw.filter(function (r) { return r.pct > 0; }).length / Math.max(1, usRaw.length), 0, usRaw.length, usRaw.filter(function (r) { return r.pct > 0; }).length, '行业ETF');

      const raws = cnRaw.concat(hkRaw, usRaw);
      return mapConcurrent(raws, 4, function (r) { return qKline(r.secid); }).then(function (klines) {
        return {
          sectors: raws.map(function (r, i) { return scoreSector(r, klines[i] || [], sessionOf(r.market)); }),
          marketState: marketState,
          counts: { cnInd: indClean.length, cnCon: conClean.length }
        };
      });
    });
  }
  function makeState(ratio, conc, total, up, unit) {
    let text, tone;
    if (ratio >= .8) { text = '全面扩散（健康）'; tone = 'red'; }
    else if (conc > .38 && ratio < .7) { text = '局部抱团（防集中）'; tone = 'blue'; }
    else if (ratio >= .55) { text = '温和扩散（偏强）'; tone = 'red'; }
    else if (ratio >= .35) { text = '结构分化（震荡）'; tone = ''; }
    else { text = '普遍转弱（防守）'; tone = 'green'; }
    return { text: text, tone: tone, ratio: ratio, total: total, up: up, unit: unit, conc: conc };
  }

  // ---------- Alerts ----------
  function detectAlerts(sectors) {
    const today = bjDateStr();
    let added = 0;
    sectors.forEach(function (s) {
      if (s.score < state.settings.threshold) return;
      const key = 'score:' + s.key + ':' + today;
      if (state.alerts.some(function (a) { return a.id === key; })) return;
      state.alerts.unshift({
        id: key, time: bjClock(), market: s.market, code: s.code, name: s.name,
        score: s.score, pct: s.pct, msg: '评分 ' + s.score.toFixed(1) + ' 达到预警线，' + fmtPct(s.pct)
      });
      added++;
    });
    sectors.forEach(function (s) {
      if (!s.sessOpen) return;
      const th = s.market === 'cn' ? 4 : (s.market === 'hk' ? 3 : 2);
      if (s.pct < th) return;
      const key = 'move:' + s.key + ':' + today + ':' + Math.floor(s.pct);
      if (state.alerts.some(function (a) { return a.id === key; })) return;
      state.alerts.unshift({
        id: key, time: bjClock(), market: s.market, code: s.code, name: s.name,
        score: s.score, pct: s.pct, msg: '盘中异动 ' + fmtPct(s.pct) + '，量比 ' + s.volRatio.toFixed(1) + '×'
      });
      added++;
    });
    state.alerts = state.alerts.slice(0, 40);
    if (added) saveStore();
    return added;
  }

  // ---------- Render ----------
  function scoreColor(s) {
    return s >= 78 ? 'var(--up)' : (s >= 65 ? 'var(--gold)' : (s >= 50 ? 'var(--accent)' : '#647a9e'));
  }
  function renderState() {
    const ms = state.marketState, sess = sessionOf('cn');
    if (!ms.cn) { document.getElementById('stateStrip').innerHTML = ''; return; }
    const c = ms.cn;
    const html = '<div class="state-card">' +
      '<div class="state-head"><div class="state-title">A股市场状态 <span class="pill ' + c.tone + '">' + c.text + '</span></div>' +
      '<span class="pill blue">' + sess.label + '</span></div>' +
      '<div class="state-desc">' + c.unit + '上涨 ' + c.up + '/' + c.total + '（' + Math.round(c.ratio * 100) + '%）' +
      (c.conc > .38 ? ' · 前十大成交占比 ' + Math.round(c.conc * 100) + '%' : '') +
      ' · 北京时间 ' + bjClock() + '，节假日以交易所公告为准</div>' +
      '<div class="mkt-mini">' +
      '<span class="mkt-chip">A股 <b>' + ms.cn.up + '/' + ms.cn.total + '</b> ' + ms.cn.text.split('（')[0] + '</span>' +
      '<span class="mkt-chip">港股 <b>' + ms.hk.up + '/' + ms.hk.total + '</b> ' + ms.hk.text.split('（')[0] + '</span>' +
      '<span class="mkt-chip">美股 <b>' + ms.us.up + '/' + ms.us.total + '</b> ' + ms.us.text.split('（')[0] + '</span>' +
      '</div></div>';
    document.getElementById('stateStrip').innerHTML = html;
  }
  function renderFilters() {
    const el = document.getElementById('filters');
    let chips = [];
    if (state.tab === 'cn') chips = [['all', '全部'], ['行业', '行业板块'], ['概念', '概念板块']];
    else if (state.tab === 'hk') chips = [['all', '恒生行业/主题指数']];
    else if (state.tab === 'us') chips = [['all', '美股行业/主题ETF']];
    else chips = [['all', '全市场'], ['行业', 'A股行业'], ['概念', 'A股概念'], ['hk', '港股'], ['us', '美股']];
    el.innerHTML = '<div class="chips">' + chips.map(function (c) {
      return '<button class="chip ' + (state.sub === c[0] ? 'active' : '') + '" data-sub="' + c[0] + '">' + c[1] + '</button>';
    }).join('') + '</div><button class="sortbtn" id="sortBtn">排序：' +
      ({ score: '综合评分', pct: '涨幅', vol: '量能', breadth: '广度' }[state.sort]) + ' ▾</button>';
  }
  function sparkline(arr) {
    if (!arr || arr.length < 2) return '';
    const mn = Math.min.apply(null, arr), mx = Math.max.apply(null, arr), span = mx - mn || 1;
    const w = 76, h = 22;
    const pts = arr.map(function (v, i) {
      return (i / (arr.length - 1) * w).toFixed(1) + ',' + (h - 2 - (v - mn) / span * (h - 4)).toFixed(1);
    }).join(' ');
    const up = arr[arr.length - 1] >= arr[0];
    return '<svg width="' + w + '" height="' + h + '" viewBox="0 0 ' + w + ' ' + h + '"><polyline fill="none" stroke="' +
      (up ? '#ff5b5b' : '#24c17a') + '" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" points="' + pts + '"/></svg>';
  }
  function visibleSectors() {
    let list = state.sectors.slice();
    if (state.nav === 'star' || state.onlyStar) list = list.filter(function (s) { return state.stars[s.key]; });
    else if (state.tab !== 'all') list = list.filter(function (s) { return s.market === state.tab; });
    if (state.sub !== 'all') {
      list = list.filter(function (s) {
        return (state.sub === '行业' || state.sub === '概念') ? (s.market === 'cn' && s.kind === state.sub) : s.market === state.sub;
      });
    }
    const k = { score: 'score', pct: 'pct', vol: 'volRatio', breadth: 'breadth' }[state.sort] || 'score';
    list.sort(function (a, b) { return b[k] - a[k]; });
    return list.slice(0, state.settings.limit);
  }
  function renderCards() {
    const el = document.getElementById('cardList');
    const list = visibleSectors();
    if (state.err && !state.sectors.length) {
      el.innerHTML = '<div class="empty">' + esc(state.err) + '<br><br><button class="btn" id="retryBtn">重新加载</button></div>';
      return;
    }
    if (!list.length) {
      el.innerHTML = '<div class="empty">' + (state.nav === 'star' ? '还没有自选板块，点击卡片右下角 ☆ 收藏' : '暂无符合条件的板块') + '</div>';
      return;
    }
    el.innerHTML = list.map(function (s, i) {
      const c = scoreColor(s.score);
      const pcls = s.pct > 0 ? 'up' : (s.pct < 0 ? 'down' : 'flat');
      const star = state.stars[s.key] ? '★' : '☆';
      const subline = s.market === 'cn'
        ? ('涨 ' + s.upCount + ' / 跌 ' + s.downCount + ' · 主力 ' + fmtPct(s.netRatio) + ' · 领涨 ' + esc(s.leader) + ' ' + fmtPct(s.leaderPct))
        : ('样本上涨 ' + Math.round(s.breadth * 100) + '% · 领涨 ' + esc(s.leader) + ' ' + fmtPct(s.leaderPct));
      return '<div class="card ' + (s.tier === 'strong' ? 'strong' : '') + '" data-key="' + esc(s.key) + '">' +
        '<div class="card-top">' +
          '<div class="rank ' + (i < 3 ? 'top' : '') + '">' + (i + 1) + '</div>' +
          '<div class="info"><div class="name-row"><span class="sname">' + esc(s.name) + '</span>' +
            '<span class="mtag">' + MKT_NAME[s.market] + '·' + s.kind + '</span><span class="code">' + esc(s.code) + '</span></div>' +
            '<div class="sub"><span>' + subline + '</span></div></div>' +
          '<div class="score-box"><div class="ring" style="--pct:' + s.score + ';--ring-c:' + c + '">' +
            '<div class="ring-in"><span class="ring-val" style="color:' + c + '">' + s.score.toFixed(0) + '</span><span class="ring-lbl">评分</span></div></div></div>' +
        '</div>' +
        '<div class="card-mid"><div class="' + pcls + ' pct">' + fmtPct(s.pct) + '</div>' +
          '<div style="display:flex;align-items:center;gap:8px">' + sparkline(s.spark) +
          '<span class="tier ' + s.tier + '">' + s.tierLabel + '</span></div></div>' +
        '<div class="dims">' + s.dims.map(function (d) {
          const r = Math.round(d.v / d.m * 100);
          return '<div class="dim"><div class="dim-l">' + esc(d.k) + '</div><div class="dim-v" style="color:' + (r >= 65 ? 'var(--up)' : 'var(--text)') + '">' +
            d.v.toFixed(0) + '/' + d.m + '</div><div class="dim-bar"><i style="width:' + r + '%;background:' + (r >= 65 ? 'var(--up)' : 'var(--accent)') + '"></i></div></div>';
        }).join('') + '</div>' +
        '<div class="tags">' + s.tags.slice(0, 4).map(function (t) {
          return '<span class="tag ' + t.c + '">' + esc(t.t) + '</span>';
        }).join('') + '</div>' +
        '<button class="star ' + (state.stars[s.key] ? 'on' : '') + '" data-star="' + esc(s.key) + '">' + star + '</button>' +
      '</div>';
    }).join('');
  }
  function renderAlertBanner() {
    const newOnes = state.alerts.filter(function (a) { return a.id.indexOf('score:') === 0 && a.time === bjClock(); });
    const b = document.getElementById('alertBanner');
    if (!newOnes.length) { b.style.display = 'none'; return; }
    b.style.display = 'flex';
    document.getElementById('alertText').textContent = '本轮新增 ' + newOnes.length + ' 个板块达到 ' + state.settings.threshold + ' 分：' +
      newOnes.slice(0, 2).map(function (a) { return a.name + '(' + fmtPct(a.pct) + ')'; }).join('、');
    document.getElementById('navAlertBadge').textContent = state.alerts.length ? ' ' + state.alerts.length : '';
  }
  function renderAll() {
    renderState(); renderFilters(); renderCards(); renderAlertBanner();
    document.getElementById('errBox').innerHTML = state.err && state.sectors.length
      ? '<div class="err">' + esc(state.err) + '</div>' : '';
  }

  // ---------- Sheets ----------
  function openSheet(html) {
    document.getElementById('sheetBody').innerHTML = '<div class="sheet-head"><div><div class="sheet-title" id="sheetTitle"></div><div class="sheet-sub" id="sheetSub"></div></div><button class="close" id="sheetClose">✕</button></div>' + html;
    document.getElementById('mask').classList.add('show');
    document.getElementById('sheet').classList.add('show');
  }
  function closeSheet() {
    document.getElementById('mask').classList.remove('show');
    document.getElementById('sheet').classList.remove('show');
  }
  function showDetail(key) {
    const s = state.sectors.find(function (x) { return x.key === key; });
    if (!s) return;
    state.detailCode = key;
    const c = scoreColor(s.score);
    const head = '<span style="color:' + c + '">' + s.score.toFixed(1) + ' 分 · ' + s.tierLabel + '</span>';
    const body = '<div class="sec"><div class="sec-h">评分拆解（满分 100）</div>' +
      s.dims.map(function (d) {
        const p = Math.round(d.v / d.m * 100);
        return '<div><div class="dim-row"><span class="dn">' + esc(d.k) + '</span><span class="dbar"><i style="width:' + p + '%"></i></span>' +
          '<span class="dv">' + d.v.toFixed(1) + '/' + d.m + '</span></div><div class="dex">' + esc(d.note) + '</div></div>';
      }).join('') + '</div>' +
      '<div class="sec"><div class="sec-h">关键量价指标</div><div class="box">' +
      '当日涨跌 <b class="' + (s.pct > 0 ? 'up' : 'down') + '">' + fmtPct(s.pct) + '</b> · 成交额 <b>' + fmtMoney(s.amount) + '</b><br>' +
      '近5日 <b>' + fmtPct(s.ret5) + '</b> · 近20日 <b>' + fmtPct(s.ret20) + '</b> · 量比 <b>' + s.volRatio.toFixed(2) + '×</b><br>' +
      '20日高低分位 <b>' + Math.round(s.pos * 100) + '%</b> · ' + (s.market === 'cn' ? ('涨跌家数 ' + s.upCount + '/' + s.downCount + ' · 主力净额 ' + fmtMoney(s.netInflow)) : ('代表样本上涨占比 ' + Math.round(s.breadth * 100) + '%')) +
      '</div></div>' +
      '<div class="sec"><div class="sec-h">触发信号</div><div class="tags">' +
      (s.tags.length ? s.tags.map(function (t) { return '<span class="tag ' + t.c + '">' + esc(t.t) + '</span>'; }).join('') : '<span class="tag">暂无突出信号</span>') +
      '</div></div>' +
      '<div class="sec"><div class="sec-h">确认与失效条件</div><div class="box"><b>✅ ' + esc(s.confirm) + '</b></div><div class="box"><b>⚠️ ' + esc(s.invalid) + '</b></div></div>' +
      (s.samples && s.samples.length ? '<div class="sec"><div class="sec-h">代表成分股（样本 ' + s.samples.length + ' 只，用于估算广度）</div><div class="box">' +
        s.samples.slice(0, 6).map(function (x) {
          return '<div class="stock-row"><span>' + esc(x.name) + ' <span class="code">' + esc(x.secid) + '</span></span><span class="' + (x.pct > 0 ? 'up' : (x.pct < 0 ? 'down' : 'flat')) + '">' + fmtPct(x.pct) + '</span></div>';
        }).join('') + '</div></div>' : '') +
      '<div class="sec"><div class="sec-h">数据口径与时点</div><div class="box">' +
      '来源：东方财富公开行情接口 · ' + MKT_NAME[s.market] + ' · ' + s.kind + ' <b>' + esc(s.code) + '</b> · 抓取时间 ' + bjClock() + '（北京时间）<br>' +
      '交易状态：' + (s.sessOpen ? '盘中实时（收盘前量能为折算值）' : '休市/最近交易日数据') +
      (s.market !== 'cn' ? '<br>说明：港美股无板块级主力资金流与全成分涨跌家数，本模型采用代表成分股样本广度 + 量价共振代理，不等同于真实资金净流入。' : '') +
      '</div></div>' +
      '<div class="sec"><div class="disclaimer-full">' + DISCLAIMER_TEXT + '</div></div>';
    openSheet(body);
    document.getElementById('sheetTitle').innerHTML = esc(s.name) + ' <span class="code">' + esc(s.code) + '</span>';
    document.getElementById('sheetSub').innerHTML = MKT_NAME[s.market] + ' · ' + s.kind + ' · ' + head;
  }
  function showSettings() {
    const st = state.settings;
    const body = '<div class="sec"><div class="sec-h">预警与刷新设置</div>' +
      '<div class="setting-row"><div><label>机会预警分数线</label><div class="hint">评分达到该值即记录预警（当前 ' + st.threshold + ' 分）</div></div>' +
      '<input type="range" id="thRange" min="60" max="90" step="1" value="' + st.threshold + '"></div>' +
      '<div class="setting-row"><div><label>自动刷新间隔</label><div class="hint">休市时自动降频至 5 分钟</div></div>' +
      '<select id="intSel"><option value="30"' + (st.interval === 30 ? ' selected' : '') + '>30 秒</option>' +
      '<option value="60"' + (st.interval === 60 ? ' selected' : '') + '>60 秒</option>' +
      '<option value="180"' + (st.interval === 180 ? ' selected' : '') + '>3 分钟</option></select></div>' +
      '<div class="setting-row"><div><label>榜单显示条数</label><div class="hint">仅影响展示，不影响计算</div></div>' +
      '<select id="limSel"><option value="20"' + (st.limit === 20 ? ' selected' : '') + '>20 条</option>' +
      '<option value="40"' + (st.limit === 40 ? ' selected' : '') + '>40 条</option>' +
      '<option value="80"' + (st.limit === 80 ? ' selected' : '') + '>80 条</option></select></div>' +
      '<div style="margin-top:14px;display:flex;gap:8px"><button class="btn" id="saveSetBtn">保存设置</button>' +
      '<button class="btn ghost" id="clearAlertBtn">清空预警</button></div></div>' +
      '<div class="sec"><div class="sec-h">评分权重说明</div><div class="box">' +
      '动量 28 分（当日涨幅 + 近5日涨幅）<br>量能 22 分（成交额 / 近5日均额，盘中按已交易时长折算）<br>' +
      '广度 20 分（A股为板块涨跌家数占比；港美股为代表样本上涨占比）<br>' +
      '资金/共振 18 分（A股为主力净占比；港美股为量价共振代理）<br>' +
      '位置/拥挤 12 分（20日高低分位，高位拥挤扣分）<br><br>' +
      '分档：≥78 强机会 · 65–77.9 关注 · 50–64.9 观察 · &lt;50 偏弱。单日信号不能直接改变配置判断，需结合确认标准与连续性。' +
      '</div></div><div class="sec"><div class="disclaimer-full">' + DISCLAIMER_TEXT + '</div></div>';
    openSheet(body);
    document.getElementById('sheetTitle').textContent = '设置与模型说明';
    document.getElementById('sheetSub').textContent = '评分、预警与刷新节奏';
  }
  function showAlerts() {
    const body = '<div class="sec"><div class="sec-h">预警记录（最近 ' + state.alerts.length + ' 条）</div>' +
      (state.alerts.length ? state.alerts.map(function (a) {
        return '<div class="stock-row" data-alert-key="' + esc(a.market + ':' + a.code) + '"><div><b>' + esc(a.name) + '</b> <span class="code">' + esc(a.code) + '</span>' +
          '<div class="hint" style="font-size:11px;color:var(--muted)">' + esc(a.time) + ' · ' + esc(a.msg) + '</div></div>' +
          '<span class="' + (a.pct > 0 ? 'up' : 'down') + '">' + fmtPct(a.pct) + '</span></div>';
      }).join('') : '<div class="box">暂无预警。当板块评分达到 ' + state.settings.threshold + ' 分或出现盘中异动时会自动记录。</div>') +
      '</div>';
    openSheet(body);
    document.getElementById('sheetTitle').textContent = '信号预警';
    document.getElementById('sheetSub').textContent = '盘中分级提醒 · 非投资建议';
  }
  function showAbout() {
    const body = '<div class="sec"><div class="box">' +
      '<b>板块雷达 · 三市场机会捕捉</b><br><br>' +
      '覆盖 A股行业/概念板块（东方财富实时板块行情，含主力净流入与涨跌家数）、恒生行业/主题指数、美股行业/主题 ETF。' +
      '每轮扫描先按快照初筛，再拉取近 65 个交易日日 K 线，按动量/量能/广度/资金共振/位置拥挤五个维度打分排序。' +
      '盘中按已交易时长折算量能，避免午间误判为缩量。<br><br>' +
      '港美股因缺少板块级主力资金流与全成分涨跌家数，使用已核实的代表成分股样本（每板块 3–6 只）估算广度，并以量价共振作为资金代理口径，界面中均明确标注。<br><br>' +
      '交易时段按北京时间判断：A股 9:30–11:30 / 13:00–15:00；港股 9:30–12:00 / 13:00–16:00；美股 21:30–04:00（冬令时）/ 22:30–05:00（夏令时）。各交易所节假日休市以官方公告为准。' +
      '</div></div><div class="sec"><div class="sec-h">免责声明</div><div class="disclaimer-full">' + DISCLAIMER_TEXT + '</div></div>';
    openSheet(body);
    document.getElementById('sheetTitle').textContent = '关于与免责声明';
    document.getElementById('sheetSub').textContent = '数据口径 · 模型边界 · 风险提示';
  }

  // ---------- Refresh loop ----------
  function scheduleNext() {
    clearTimeout(state.timer);
    const anyOpen = ['cn', 'hk', 'us'].some(function (m) { return sessionOf(m).open; });
    const ms = (anyOpen ? state.settings.interval : Math.max(state.settings.interval, 300)) * 1000;
    state.timer = setTimeout(refresh, ms);
  }
  function refresh() {
    if (state.loading) return;
    state.loading = true;
    document.getElementById('liveDot').classList.remove('off');
    document.getElementById('refreshBtn').style.opacity = '.5';
    buildCandidates().then(function (res) {
      state.sectors = res.sectors;
      state.marketState = res.marketState;
      state.lastFetch = Date.now();
      state.err = '';
      detectAlerts(res.sectors);
      renderAll();
      if (state.detailCode) showDetail(state.detailCode);
    }).catch(function (e) {
      if (window.console && console.error) console.error('[SectorRadar]', e && e.stack ? e.stack : e);
      state.err = '行情数据获取失败：' + (e && e.message ? e.message : '网络异常') + '，请检查网络后重试。';
      document.getElementById('liveDot').classList.add('off');
      renderAll();
    }).then(function () {
      state.loading = false;
      document.getElementById('refreshBtn').style.opacity = '1';
      scheduleNext();
    });
  }

  // ---------- Events ----------
  function bindEvents() {
    document.getElementById('marketTabs').addEventListener('click', function (e) {
      const b = e.target.closest('.tab'); if (!b) return;
      state.tab = b.dataset.mkt; state.sub = 'all'; state.onlyStar = false; state.nav = 'rank';
      Array.prototype.forEach.call(this.querySelectorAll('.tab'), function (x) { x.classList.toggle('active', x === b); });
      Array.prototype.forEach.call(document.querySelectorAll('nav button'), function (x) { x.classList.toggle('active', x.dataset.nav === 'rank'); });
      renderFilters(); renderCards();
    });
    document.getElementById('filters').addEventListener('click', function (e) {
      const c = e.target.closest('.chip');
      if (c) { state.sub = c.dataset.sub; renderFilters(); renderCards(); return; }
      if (e.target.closest('#sortBtn')) {
        const order = ['score', 'pct', 'vol', 'breadth'];
        state.sort = order[(order.indexOf(state.sort) + 1) % order.length];
        renderFilters(); renderCards();
      }
    });
    document.getElementById('cardList').addEventListener('click', function (e) {
      const st = e.target.closest('[data-star]');
      if (st) {
        const k = st.dataset.star;
        state.stars[k] = !state.stars[k];
        saveStore(); renderCards();
        toast(state.stars[k] ? '已加入自选' : '已取消自选');
        return;
      }
      const card = e.target.closest('[data-key]');
      if (card) showDetail(card.dataset.key);
      if (e.target.closest('#retryBtn')) refresh();
    });
    document.getElementById('refreshBtn').addEventListener('click', refresh);
    document.getElementById('settingsBtn').addEventListener('click', showSettings);
    document.getElementById('disclaimerLink').addEventListener('click', showAbout);
    document.getElementById('alertViewBtn').addEventListener('click', showAlerts);
    document.getElementById('mask').addEventListener('click', closeSheet);
    document.getElementById('sheetBody').addEventListener('click', function (e) {
      if (e.target.closest('#sheetClose')) { closeSheet(); return; }
      if (e.target.closest('#saveSetBtn')) {
        state.settings.threshold = +document.getElementById('thRange').value;
        state.settings.interval = +document.getElementById('intSel').value;
        state.settings.limit = +document.getElementById('limSel').value;
        saveStore(); closeSheet(); scheduleNext(); renderAlertBanner(); toast('设置已保存');
      }
      if (e.target.closest('#clearAlertBtn')) {
        state.alerts = []; saveStore(); closeSheet(); renderAlertBanner(); toast('预警已清空');
      }
      const ar = e.target.closest('[data-alert-key]');
      if (ar) showDetail(ar.dataset.alertKey);
    });
    document.querySelector('nav').addEventListener('click', function (e) {
      const b = e.target.closest('button[data-nav]'); if (!b) return;
      state.nav = b.dataset.nav;
      Array.prototype.forEach.call(this.querySelectorAll('button'), function (x) { x.classList.toggle('active', x === b); });
      if (state.nav === 'alert') { showAlerts(); return; }
      if (state.nav === 'about') { showAbout(); return; }
      if (state.nav === 'star') { toast('已切换到自选列表'); }
      renderCards();
    });
  }

  // ---------- init ----------
  loadStore();
  bindEvents();
  document.getElementById('clock').textContent = bjClock();
  state.clockTimer = setInterval(function () {
    document.getElementById('clock').textContent = bjClock();
    renderState();
  }, 30000);
  refresh();
})();
