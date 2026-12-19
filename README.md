# 小课表 · Xiao Ke Biao

一个原生 Android 课表 App：从学校教务系统一键导入课表，自动识别单双周，桌面小组件看课，上课前提醒。

> 作者：**天窗tianchuang**
> 版权：© 2026 天窗tianchuang，保留所有权利
> 授权：**PolyForm Noncommercial License 1.0.0** —— 仅允许个人学习、研究、自用等**非商业**用途，**禁止任何商业使用**。

---

## 功能

**导入**
- 内置浏览器打开学校教务系统（正方 jwglxt），登录后一键抓取本页课表
- 支持教务导出的 **PDF**、网页源码 **HTML**、**ICS** 日历文件、文本粘贴
- 支持 **分享码**（`KB1:` 开头）与 JSON 备份，同学之间可直接互传整张课表
- 导入前自动快照，可撤销

**课表自身**
- 单双周按周次编号判定：第 1、3、5… 周为单周，2、4、6… 周为双周
- 调课：覆盖整学期的正常导入；仅少数几周且时间地点不同的按“临时调整”处理，原课让位
- 停课不导入；教室统一为「楼名 + 房间号」口径
- 同一节课去重合并（课名 + 时间 + 周次 + 教室 + 教师全同才算同一节）
- 第 1 周周一可自定义，当前第几周可手动指定，支持“把本周设为第 1 周”校正

**显示**
- 周视图 / 日程（按天）双页签，显示周末可开关
- 非本周课程可半透明垫底显示，透明度 5%–90% 可调
- 自定义背景照片、淡化程度、无课时的空视图图片

**桌面小组件**
- 只有一个组件「小课表」，可在周视图 / 日视图之间切换（组件右上角小胶囊按钮也可直接切换）
- 6 款内置边框：无边框 / 细线灰边 / 深色描边 / 主题蓝描边 / 虚线描边 / 双线描边
- 背景支持白底 / 自定义图片 / 磨砂半透，图片淡化 0%–90%

**提醒**
- 上课前 5–30 分钟静默通知，可单独开关响铃、震动、亮屏横幅
- 后台感知开关：关闭后 App 在后台不联网、不读位置
- 通知点击不跳转，不打断当前操作

---

## 编译

工程为**纯手工构建**（不使用 Gradle，无 AndroidX 依赖），需要 JDK 17 + Android SDK（build-tools / platform 35）+ PDFBox-Android。

```bash
bash android/setup_sdk.sh   # 首次：下载并摆放 JDK / SDK / PDFBox（如本机已就绪可跳过）
bash android/build.sh       # 编译、打包、自签名，产物落到项目根目录 课表.apk
```

签名信息：`android/keystore.jks`，alias `kebiao`，storepass / keypass 均为 `kebiao123`（仅用于本地自签名，请勿用于正式发布渠道）。

最低支持 Android 5.0（API 21），targetSdk 34。

---

## 目录结构

```
android/
  AndroidManifest.xml
  build.sh              # aapt2 → javac → d8 → zipalign → apksigner
  setup_sdk.sh          # 环境准备
  src/com/kebiao/app/   # 全部 Java 源码
  res/                  # 布局、图标、小组件配置
LICENSE                 # PolyForm Noncommercial 1.0.0
```

主要类：`Store`（数据与周次）、`TimetableView`（周视图绘制）、`GluedImporter` / `ListImporter` / `HtmlImporter` / `PdfImporter`（导入）、`Consistency` / `ImportQA`（清洗与去重）、`WidgetProvider` / `WidgetDraw`（桌面组件）、`Remind`（提醒）。

---

## 授权与使用限制

本项目采用 **PolyForm Noncommercial License 1.0.0**，全文见 [LICENSE](LICENSE)。

简单说：

- ✅ 可以：个人学习、课程作业、科研自用、修改代码自己用、把改过的版本免费分享给同学
- ✅ 可以：教育机构、公益组织等**非商业**场景内部使用
- ❌ 不可以：任何商业用途，包括但不限于商店付费/免费上架带货、广告变现、付费定制、捆绑销售、企业内部商业运营
- ❌ 不可以：去掉版权与作者署名后二次发布

分发时必须保留 `LICENSE` 与作者署名：

```
Required Notice: Copyright 2026 天窗tianchuang. All rights reserved.
```
