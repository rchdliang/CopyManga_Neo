<div align="center">
  <img width="128" height="128" src="app/src/main/ic_launcher-playstore.png" alt="CopyManga Neo 图标">
  <h1>CopyManga Neo</h1>
  <p>基于 Kotlin 与 Jetpack Compose 的<a href="https://copy4000.com/">拷贝漫画</a>第三方客户端，可发现、收藏和离线阅读漫画与轻小说。</p>
  <p>
    <a href="https://github.com/rchdliang/CopyManga_Neo/stargazers"><img src="https://img.shields.io/github/stars/rchdliang/CopyManga_Neo" alt="GitHub Stars"></a>
    <a href="https://github.com/rchdliang/CopyManga_Neo/releases"><img src="https://img.shields.io/github/downloads/rchdliang/CopyManga_Neo/total" alt="GitHub Downloads"></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/rchdliang/CopyManga_Neo" alt="License"></a>
  </p>
</div>

<p align="center">
  <a href="https://github.com/rchdliang/CopyManga_Neo/releases/latest">下载最新</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/rchdliang/CopyManga_Neo/issues">反馈问题</a>
</p>

## 下载安装

| 平台 | 安装方式 |
| --- | --- |
| Android 12 及以上 | 下载 APK。大多数手机和平板选 `arm64-v8a`，不确定时选 `universal` 通用包。 |
| Windows x64 | 下载 `setup.exe` 安装，或解压 `portable.zip` 直接运行。 |
| iOS 16 及以上 | 下载未签名的 `.ipa`，通过 SideStore 或 AltStore 签名安装。下载漫画时请保持应用在前台。 |

Android 和 Windows 是主要测试平台，也提供[开发版下载](https://github.com/rchdliang/CopyManga_Neo/actions/workflows/cmp-release.yml?query=branch%3ACMP)；iOS 的常用基本功能已在真机上测试；
macOS、Linux 和 Web 版极少/未经实机测试，安装包和构建方式见[其他平台构建说明](docs/BUILDING.md)。

## 界面截图

以下 10 张实拍图来自运行 1.1.3 的 Android 平板，分辨率为 3048 × 2032。

<table>
<tr><th>首页 · 标签黑名单与排行</th><th>漫画双页阅读</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-home.png"><img src="screenshots/cmp/android-tablet-home.png" width="450" alt="首页模糊命中黑名单的作品封面，排行榜在封面右上角显示名次"></a></td><td><a href="screenshots/cmp/android-tablet-comic-reader.png"><img src="screenshots/cmp/android-tablet-comic-reader.png" width="450" alt="横屏并排显示漫画第 4–5 页，底部为阅读进度与工具栏"></a></td></tr>
<tr><th>轻小说双栏阅读</th><th>离线下载 · 批量选章</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-novel-reader.png"><img src="screenshots/cmp/android-tablet-novel-reader.png" width="450" alt="轻小说正文分为左右两栏，阅读工具栏显示卷名与进度"></a></td><td><a href="screenshots/cmp/android-tablet-download-selection.png"><img src="screenshots/cmp/android-tablet-download-selection.png" width="450" alt="下载管理已选中两章，展开的菜单可选择两端之间的章节"></a></td></tr>
</table>

<details>
<summary>浏览与书架</summary>

<table>
<tr><th>搜索与筛选</th><th>书架 · 排序</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-search.png"><img src="screenshots/cmp/android-tablet-search.png" width="450" alt="搜索页按冒险题材筛选漫画，以双列展示结果"></a></td><td><a href="screenshots/cmp/android-tablet-bookshelf.png"><img src="screenshots/cmp/android-tablet-bookshelf.png" width="450" alt="漫画书架展开排序菜单，当前按阅读时间降序排列"></a></td></tr>
<tr><th>作品详情</th><th>专题</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-detail.png"><img src="screenshots/cmp/android-tablet-detail.png" width="450" alt="漫画详情展示题材、继续阅读入口与章节列表"></a></td><td><a href="screenshots/cmp/android-tablet-topics.png"><img src="screenshots/cmp/android-tablet-topics.png" width="450" alt="漫画专题按双栏展示各期推荐"></a></td></tr>
<tr><th>探索 · 漫画推荐</th><th>我的</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-explore.png"><img src="screenshots/cmp/android-tablet-explore.png" width="450" alt="漫画推荐以三栏展示作品封面、题材和简介"></a></td><td><a href="screenshots/cmp/android-tablet-profile.png"><img src="screenshots/cmp/android-tablet-profile.png" width="450" alt="已登录的个人页同时展示阅读记录、网络连接与应用设置"></a></td></tr>
</table>

</details>

<details>
<summary>阅读设置与画质增强</summary>

以下三张使用同版本的 Compose 原生界面测试渲染。

<table>
<tr><th>阅读设置</th><th>显示设置</th></tr>
<tr><td><a href="screenshots/cmp/render-reader-settings.png"><img src="screenshots/cmp/render-reader-settings.png" width="450" alt="阅读设置"></a></td><td><a href="screenshots/cmp/render-reader-display.png"><img src="screenshots/cmp/render-reader-display.png" width="450" alt="显示设置"></a></td></tr>
</table>

[查看画质增强面板](screenshots/cmp/render-reader-quality.png)

</details>

## 功能

- **探索与追更**　按作品、作者、汉化组或题材搜索，把漫画和轻小说加入书架，看更新、接着上次的位置读。
- **阅读漫画**　支持单页、双页和竖向连续阅读，可切换左右翻页方向，也能为某一章单独调整双页配对。部分设备支持锐化和实验性画质修复。
- **Android 鼠标与手写笔**　读漫画时可用鼠标滚轮翻页，右键打开阅读设置。用手写笔轻点页面两侧可翻页，轻点中央可呼出工具栏。
- **阅读轻小说**　可滚动或分页阅读，调整字体和单双栏排版，搜索正文、添加书签和标注。
- **离线阅读与导出**　无限制下载，可暂停和继续。漫画支持保存单张图片，也可将章节导出为 ZIP 或 CBZ。
- **个性化与备份**　可切换深浅主题、将繁体文字转为简体。备份可勾选偏好设置、书签与标注、阅读记录、离线作品和账号登录状态，恢复时逐项选择合并或替换。
- **WebDAV 自动同步**　在「我的 → 数据管理」连接同一可写目录，应用会在其中创建 `CopyManga Neo` 文件夹。切章、切卷或退出阅读器时同步阅读进度，书签、小说标注和书架阅读状态也可跨设备使用。所有偏好由各设备独立保存。

## 反馈与开发

遇到问题时，请附上应用版本、设备型号、系统版本和复现步骤。如需附日志，可在「我的 → 设置 → 数据管理 → 诊断日志」导出，分享前请检查其中的内容。[提交问题](https://github.com/rchdliang/CopyManga_Neo/issues)

开发环境、各平台构建和打包步骤见[构建说明](docs/BUILDING.md)。另有[架构说明](docs/ARCHITECTURE.md)、[画质修复说明](docs/READER-RESTORATION.md)和[备份范围](PERSISTENCE.md)。

## 项目与许可

本项目为 AI 辅助开发的个人学习和测试项目，与[拷貝漫畫](https://copy4000.com/)官方无关，不接受赞助。漫画、轻小说和截图中的作品内容归原作者及相关权利方所有。

项目代码采用 [GPL-3.0](LICENSE)。感谢 [fumiama/copymanga](https://github.com/fumiama/copymanga)、[OpenCC](https://github.com/BYVoid/OpenCC)、[Anime4K](https://github.com/bloc97/Anime4K) 和 [Vulkan-Headers](https://github.com/KhronosGroup/Vulkan-Headers)。轻小说阅读器的部分代码改编自 [Kixyu Book](https://github.com/kkyu9527/kixyubook)。第三方组件、词典和模型保留各自的版权与许可声明。