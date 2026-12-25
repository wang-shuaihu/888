# 板块雷达 · SectorRadar

一个面向 A股、港股、美股的板块机会雷达 App，用多维评分模型实时捕捉「哪个板块可能有机会买入」。基于 **Kotlin Multiplatform + Compose Multiplatform**，同一套代码同时输出 Android APK 与 Windows 桌面程序。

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
├── kotlin-app/                        # Kotlin Multiplatform 双端工程（主）
│   ├── composeApp/src/
│   │   ├── commonMain/                # 三端共享：行情接口、评分模型、Compose 界面
│   │   │   └── .../sectorradar/
│   │   │       ├── RadarApi.kt        # 东方财富接口 + 多域名回退重试
│   │   │       ├── Scoring.kt         # 五维评分模型
│   │   │       ├── RadarViewModel.kt  # 状态、自选、预警、自动刷新
│   │   │       ├── App.kt / Dialogs.kt / Components.kt
│   │   │       └── Config.kt          # 板块池与代表成分股（生成）
│   │   ├── androidMain/               # Android 入口（Activity + OkHttp 网络 + 本地存储）
│   │   └── desktopMain/               # Windows 入口（java.net.http + 本地 JSON 存储）
│   └── build.gradle.kts               # 双 target：androidTarget + jvm("desktop")
├── android/                           # 早期 WebView 版（已被 kotlin-app 取代，保留作参考）
├── tools/
│   ├── build-kotlin.sh                # 一键构建 APK + Windows 免安装包
│   ├── generate_kotlin_config.py      # 从板块数据生成 Kotlin 配置
│   ├── build-apk.sh                   # WebView 版构建脚本（旧）
│   ├── preview_server.py              # 浏览器预览 + 行情代理
│   ├── verify_baskets.py              # 核实港美股代表成分股代码
│   └── make_icons.py                  # 生成启动图标
└── README.md
```

共享层用 `expect/actual` 抽象平台差异：网络（Android 用 OkHttp，Windows 用 `java.net.http`）与存储（Android 用 `SharedPreferences`，Windows 用本地 JSON 文件）；评分模型、行情解析、交易时段判断与整套 Compose 界面三端复用。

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

### 构建双端产物（Kotlin 版，Windows / Git Bash）

需要：JDK 17+（建议 21）、Android SDK（platforms/android-34、build-tools/35.0.0）、Gradle 8.10.2。

```bash
# 首次：将 gradle-8.10.2-bin.zip 解压到 build/gradle-8.10.2
bash tools/build-kotlin.sh
```

产物：
- `sector-radar-native.apk` —— Android 原生 App（已签名）。
- `SectorRadar-windows-x64.zip` —— Windows 免安装桌面程序（解压后运行 `SectorRadar.exe`）。

桌面版冒烟测试（拉真实行情并校验评分）：

```bash
"kotlin-app/composeApp/build/compose/binaries/main/app/SectorRadar/SectorRadar.exe" --smoke
```

### 构建 WebView 版 APK（旧方案）

```bash
bash tools/build-apk.sh   # 产物：sector-radar.apk
```

### 修改板块池

`android/assets/data.js` 中的板块与代表成分股由 `tools/verify_baskets.py` 通过接口核实后生成；修改脚本中的 `US_SECTORS` / `HK_SECTORS` 后重新运行：

```bash
cd tools
python verify_baskets.py
```

再运行构建脚本重新生成 APK。

## 安装

- **Android**：将 `sector-radar-native.apk` 传到手机，允许「安装未知来源应用」后安装。最低支持 Android 8.0（API 24）。
- **Windows**：解压 `SectorRadar-windows-x64.zip`，运行 `SectorRadar.exe`。

## 免责声明

> **免责声明**：以上内容基于公开数据和量化分析，仅供参考，不构成投资建议。市场有风险，投资需谨慎。任何投资决策应结合个人风险承受能力、资金状况和投资目标独立判断，必要时咨询持牌专业机构。过往表现不预示未来收益。
