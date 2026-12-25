# 板块雷达 · SectorRadar

一个面向 A股、港股、美股的 Android 板块机会雷达 App，用多维评分模型实时捕捉「哪个板块可能有机会买入」。

## 功能

- **三市场覆盖**
  - A股：东方财富行业/概念板块，含主力净流入、涨跌家数、领涨股。
  - 港股：恒生行业/主题指数 + 代表成分股样本广度。
  - 美股：SPDR 行业 ETF 与主题 ETF + 代表成分股样本广度。
- **多维评分模型**（满分 100）
  - 动量 28 分：当日涨幅 + 近 5 日涨幅。
  - 量能 22 分：成交额 / 近 5 日均额，盘中按已交易时长折算。
  - 广度 20 分：A股用真实涨跌家数，港美股用代表样本上涨占比。
  - 资金 / 共振 18 分：A股用主力净占比，港美股用量价共振代理。
  - 位置 / 拥挤 12 分：20 日高低分位，高位拥挤扣分。
- **分档提醒**：≥78 强机会 / 65–77.9 关注 / 50–64.9 观察 / <50 偏弱。
- **交互**：市场切换、行业/概念筛选、排序、自选收藏、详情评分拆解、确认/失效条件、预警记录、自动刷新节奏设置。

## 技术结构

```
sector-radar/
├── android/
│   ├── AndroidManifest.xml
│   ├── assets/                 # 前端页面与配置（打包进 APK）
│   │   ├── index.html
│   │   ├── app.js
│   │   └── data.js             # 三市场板块池与代表成分股
│   ├── res/                    # 图标与字符串资源
│   └── src/com/workbuddy/sectorradar/MainActivity.java
├── tools/
│   ├── build-apk.sh            # 免 Gradle 编译签名脚本
│   ├── preview_server.py       # 本地预览 + 行情代理
│   ├── preview-server.js       # Node 版预览服务（可选）
│   ├── verify_baskets.py       # 核实港美股代表成分股代码
│   ├── verify-ui.js            # 无头浏览器交互验证
│   └── make_icons.py           # 生成启动图标
└── README.md
```

App 为原生 WebView 容器，行情请求通过 Java `NativeBridge` 发出，绕过 WebView 跨域限制；前端资源全部内置在 `assets/`，无需额外服务器即可运行。

## 数据来源

- 东方财富公开行情接口：
  - 板块列表：`push2.eastmoney.com/api/qt/clist/get`
  - 批量行情：`push2.eastmoney.com/api/qt/ulist.np/get`
  - 历史 K 线：`push2his.eastmoney.com/api/qt/stock/kline/get`
- 港美股因无板块级主力资金流与全成分涨跌家数，使用**代表成分股样本**估算广度，并以**量价共振**作为资金代理，界面中均明确标注。
- 所有行情节点均支持多域名自动回退与重试。

## 构建与预览

### 本地预览

```bash
cd tools
python preview_server.py
# 浏览器打开 http://127.0.0.1:8765/
```

### 构建 APK（Windows / Git Bash）

需要：JDK 11、Android SDK（含 platforms/android-34 与 build-tools/35.0.0）。

```bash
bash tools/build-apk.sh
```

产物：`sector-radar.apk`。首次运行会自动生成调试签名密钥并保存在 `build/`，该目录已被 `.gitignore` 排除，请勿提交密钥。

### 修改板块池

`android/assets/data.js` 中的板块与代表成分股由 `tools/verify_baskets.py` 通过接口核实后生成；修改脚本中的 `US_SECTORS` / `HK_SECTORS` 后重新运行：

```bash
cd tools
python verify_baskets.py
```

再运行构建脚本重新生成 APK。

## 安装

将 `sector-radar.apk` 传到 Android 手机，允许「安装未知来源应用」后安装。最低支持 Android 8.0（API 24）。

## 免责声明

> **免责声明**：以上内容基于公开数据和量化分析，仅供参考，不构成投资建议。市场有风险，投资需谨慎。任何投资决策应结合个人风险承受能力、资金状况和投资目标独立判断，必要时咨询持牌专业机构。过往表现不预示未来收益。
