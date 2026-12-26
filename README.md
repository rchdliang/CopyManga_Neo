<div align="center">
  <img width="128" height="128" src="app/src/main/ic_launcher-playstore.png" alt="CopyManga Neo 图标">
  <h1>CopyManga Neo</h1>
  <p>基于 Kotlin 与 Compose Multiplatform 的<a href="https://copy4000.com/">拷贝漫画</a>第三方客户端，支持漫画与轻小说浏览、追更与离线阅读。</p>
  <p>
    <a href="https://github.com/rchdliang/CopyManga_Neo/releases/latest"><img src="https://img.shields.io/github/v/release/rchdliang/CopyManga_Neo" alt="Latest Release"></a>
    <a href="https://github.com/rchdliang/CopyManga_Neo/stargazers"><img src="https://img.shields.io/github/stars/rchdliang/CopyManga_Neo" alt="GitHub Stars"></a>
    <a href="https://github.com/rchdliang/CopyManga_Neo/releases"><img src="https://img.shields.io/github/downloads/rchdliang/CopyManga_Neo/total" alt="GitHub Downloads"></a>
    <a href="LICENSE"><img src="https://img.shields.io/github/license/rchdliang/CopyManga_Neo" alt="License"></a>
  </p>
</div>

<p align="center">
  <a href="https://github.com/rchdliang/CopyManga_Neo/releases/latest">下载最新</a>
  &nbsp;·&nbsp;
  <a href="./docs/USER-GUIDE.md"><strong>使用说明</strong></a>
  &nbsp;·&nbsp;
  <a href="./docs/FAQ.md">FAQ</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/rchdliang/CopyManga_Neo/discussions/categories/q-a">Discussions Q&amp;A</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/rchdliang/CopyManga_Neo/issues">Issues</a>
</p>

## 下载安装

| 平台 | 安装方式 |
| --- | --- |
| Android 12 及以上 | 下载 APK（一般选 `arm64-v8a`，不确定选 `universal`）。 |
| Windows x64 | 下载 `setup.exe` 安装，或解压 `portable.zip` 直接运行。 |
| iOS 16 及以上 | 下载未签名的 `.ipa`，通过 SideStore 或 AltStore 签名安装。 |

Android 与 Windows 为主力平台，iOS 支持自签安装；macOS / Linux 及自行构建见[构建说明](docs/BUILDING.md)。想提前体验最新改动可下载[开发版](https://github.com/rchdliang/CopyManga_Neo/actions/workflows/cmp-release.yml?query=branch%3ACMP)（需登录 GitHub 下载 Artifacts）。

## 界面截图

以下为 [v1.1.5](https://github.com/rchdliang/CopyManga_Neo/releases/tag/v1.1.5) 的 Android 真机截图。

### 手机竖屏

<table>
<tr><th>首页 · 标签黑名单</th><th>作品详情</th><th>漫画阅读</th><th>轻小说阅读</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/home.jpg"><img src="screenshots/phone/home.jpg" width="205" alt="手机首页，热门更新中命中标签黑名单的封面自动模糊"></a></td>
  <td align="center"><a href="screenshots/phone/detail.jpg"><img src="screenshots/phone/detail.jpg" width="205" alt="手机作品详情页，展示继续阅读、题材标签与章节列表"></a></td>
  <td align="center"><a href="screenshots/phone/comic-reader.jpg"><img src="screenshots/phone/comic-reader.jpg" width="205" alt="手机竖屏漫画阅读与底部进度工具栏"></a></td>
  <td align="center"><a href="screenshots/phone/novel-reader.jpg"><img src="screenshots/phone/novel-reader.jpg" width="205" alt="手机深色模式轻小说竖屏阅读与浮动工具栏"></a></td>
</tr>
</table>

### 平板 / 大屏适配

<table>
<tr><th>漫画双页阅读</th><th>轻小说双栏阅读</th></tr>
<tr><td><a href="screenshots/tablet/comic-reader.jpg"><img src="screenshots/tablet/comic-reader.jpg" width="450" alt="平板横屏漫画双页阅读与配页调整"></a></td><td><a href="screenshots/tablet/novel-reader.jpg"><img src="screenshots/tablet/novel-reader.jpg" width="450" alt="平板横屏轻小说双栏阅读"></a></td></tr>
<tr><th>下载管理</th><th>书架 · 排序</th></tr>
<tr><td><a href="screenshots/tablet/downloads.jpg"><img src="screenshots/tablet/downloads.jpg" width="450" alt="下载任务进度与已下载作品列表"></a></td><td><a href="screenshots/tablet/bookshelf.jpg"><img src="screenshots/tablet/bookshelf.jpg" width="450" alt="书架与排序菜单"></a></td></tr>
</table>

<details>
<summary>更多截图</summary>

<table>
<tr><th>我的</th><th>阅读信息自定义</th></tr>
<tr><td><a href="screenshots/tablet/profile.jpg"><img src="screenshots/tablet/profile.jpg" width="450" alt="深色模式个人页与设置入口"></a></td><td><a href="screenshots/tablet/reading-info.jpg"><img src="screenshots/tablet/reading-info.jpg" width="450" alt="全屏实时预览并调整阅读信息边距与样式"></a></td></tr>
<tr><th>首页 · 排行</th><th>作品详情</th></tr>
<tr><td><a href="screenshots/tablet/home.jpg"><img src="screenshots/tablet/home.jpg" width="450" alt="平板首页推荐、排行与标签黑名单"></a></td><td><a href="screenshots/tablet/detail.jpg"><img src="screenshots/tablet/detail.jpg" width="450" alt="平板作品详情与分组章节列表"></a></td></tr>
<tr><th>本地阅读记录</th><th>搜索与筛选</th></tr>
<tr><td><a href="screenshots/tablet/local-history.jpg"><img src="screenshots/tablet/local-history.jpg" width="450" alt="本地漫画与轻小说阅读记录"></a></td><td><a href="screenshots/tablet/search.jpg"><img src="screenshots/tablet/search.jpg" width="450" alt="按题材与关键词搜索筛选"></a></td></tr>
<tr><th>专题</th><th>探索 · 漫画推荐</th></tr>
<tr><td><a href="screenshots/tablet/topics.jpg"><img src="screenshots/tablet/topics.jpg" width="450" alt="漫画专题列表"></a></td><td><a href="screenshots/tablet/explore.jpg"><img src="screenshots/tablet/explore.jpg" width="450" alt="三栏漫画推荐"></a></td></tr>
</table>

#### 轻小说辅助功能（手机竖屏）

<table>
<tr><th>章节目录</th><th>全书搜索</th><th>本卷插图</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/novel-directory.jpg"><img src="screenshots/phone/novel-directory.jpg" width="260" alt="轻小说分卷与章节目录"></a></td>
  <td align="center"><a href="screenshots/phone/novel-search.jpg"><img src="screenshots/phone/novel-search.jpg" width="260" alt="轻小说全书正文搜索"></a></td>
  <td align="center"><a href="screenshots/phone/novel-illustrations.jpg"><img src="screenshots/phone/novel-illustrations.jpg" width="260" alt="轻小说本卷插图浏览与导出"></a></td>
</tr>
</table>

</details>

## 功能

- **浏览与追更**：支持漫画与轻小说搜索筛选、书架追更、长按卡片预览，以及内容黑名单（模糊封面或完全隐藏）。
- **漫画阅读**：支持单页、双页（可按章微调配页）与条漫模式，支持自定义阅读信息、锐化与画质修复；支持键鼠与手写笔翻页（实测小米平板 6S Pro 配套手写笔支持按键翻页）。
- **轻小说阅读**：支持滚动与分页、单双栏排版、字体调整、全书搜索、书签与文本标注，同样支持键盘与手写笔翻页。
- **离线与导出**：无限制离线下载，漫画支持保存单图或将章节导出为 ZIP / CBZ。
- **跨设备与同步**：支持通过 WebDAV 自动同步阅读进度、书签、标注、书架状态与内容黑名单，支持导出/导入登录凭据实现多设备登录。
- **外观与备份**：支持深浅色与多套主题配色、繁简转换，以及按需本地备份与恢复。

## 反馈与开发

遇到问题可先查阅 [FAQ](./docs/FAQ.md) 与[排查指南](./docs/TROUBLESHOOTING.md)；使用疑问请到 [Discussions Q&A](https://github.com/rchdliang/CopyManga_Neo/discussions/categories/q-a)，Bug 反馈或功能建议请提 [Issue](https://github.com/rchdliang/CopyManga_Neo/issues/new/choose)。

开发环境与构建步骤见[构建说明](docs/BUILDING.md)，另附[架构说明](docs/ARCHITECTURE.md)与[画质修复说明](docs/READER-RESTORATION.md)。

## 项目与许可

本项目为非官方第三方客户端，与[拷贝漫画](https://copy4000.com/)官方无关，不接受赞助；漫画、轻小说及截图中的作品内容归原作者及相关权利方所有。

代码采用 [GPL-3.0](LICENSE) 开源。感谢 [fumiama/copymanga](https://github.com/fumiama/copymanga)、[OpenCC](https://github.com/BYVoid/OpenCC)、[Anime4K](https://github.com/bloc97/Anime4K)、[Vulkan-Headers](https://github.com/KhronosGroup/Vulkan-Headers) 与 [Kixyu Book](https://github.com/kkyu9527/kixyubook)（详见[第三方声明](THIRD_PARTY_NOTICES.md)）。