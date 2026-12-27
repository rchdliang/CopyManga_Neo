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

以下为 [v1.2.0](https://github.com/rchdliang/CopyManga_Neo/releases/tag/v1.2.0) 的 Android 真机截图，点击可查看原图。

### 手机竖屏

<table>
<tr><th>首页</th><th>漫画详情</th><th>漫画阅读</th><th>轻小说阅读</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/v1.2.0-01-home-top.jpg"><img src="screenshots/phone/v1.2.0-01-home-top.jpg" width="205" alt="手机首页，展示漫画推荐、轻小说与热门更新"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-02-comic-detail.jpg"><img src="screenshots/phone/v1.2.0-02-comic-detail.jpg" width="205" alt="手机漫画详情页，展示简介、标签、继续阅读与章节列表"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-03-comic-reader.jpg"><img src="screenshots/phone/v1.2.0-03-comic-reader.jpg" width="205" alt="手机竖屏漫画阅读与底部进度工具栏"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-04-novel-reader-dark.jpg"><img src="screenshots/phone/v1.2.0-04-novel-reader-dark.jpg" width="205" alt="手机深色模式轻小说阅读与浮动工具栏"></a></td>
</tr>
</table>

<details>
<summary>更多手机截图 · 轻小说工具、内容黑名单与设置</summary>

#### 轻小说阅读工具

<table>
<tr><th>章节目录</th><th>全书搜索</th><th>本卷插图</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/v1.2.0-05-novel-toc.jpg"><img src="screenshots/phone/v1.2.0-05-novel-toc.jpg" width="260" alt="轻小说分卷与章节目录，高亮当前阅读章节"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-06-novel-search.jpg"><img src="screenshots/phone/v1.2.0-06-novel-search.jpg" width="260" alt="轻小说全书正文搜索与匹配结果"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-07-novel-illustrations.jpg"><img src="screenshots/phone/v1.2.0-07-novel-illustrations.jpg" width="260" alt="轻小说本卷插图浏览与打包导出"></a></td>
</tr>
</table>

#### 内容黑名单

支持按标签或作品屏蔽，命中后可仅模糊封面或完全隐藏；下图以《天国降临》演示封面模糊效果。

<table>
<tr><th>标签黑名单</th><th>作品黑名单</th><th>封面模糊效果</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/v1.2.0-20-blacklist-tags.jpg"><img src="screenshots/phone/v1.2.0-20-blacklist-tags.jpg" width="260" alt="内容黑名单的标签屏蔽列表与完全隐藏开关"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-20-blacklist-works.jpg"><img src="screenshots/phone/v1.2.0-20-blacklist-works.jpg" width="260" alt="内容黑名单的作品屏蔽列表与移除入口"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-01-home-blocked.jpg"><img src="screenshots/phone/v1.2.0-01-home-blocked.jpg" width="260" alt="首页中命中黑名单的《天国降临》仅模糊封面并保留卡片"></a></td>
</tr>
</table>

#### 详情加载、触感与存储

<table>
<tr><th>作品详情加载</th><th>触感反馈</th><th>存储与数据</th></tr>
<tr>
  <td align="center"><a href="screenshots/phone/v1.2.0-23-network-preload.jpg"><img src="screenshots/phone/v1.2.0-23-network-preload.jpg" width="260" alt="网络与连接中的作品详情加载策略与缓存刷新周期"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-25-haptic-top.jpg"><img src="screenshots/phone/v1.2.0-25-haptic-top.jpg" width="260" alt="触感反馈总开关及阅读、滚动与导航分项开关"></a></td>
  <td align="center"><a href="screenshots/phone/v1.2.0-26-storage.jpg"><img src="screenshots/phone/v1.2.0-26-storage.jpg" width="260" alt="存储与数据页，可分别设置缓存目录和下载目录"></a></td>
</tr>
</table>

</details>

### 平板 / 大屏适配

<table>
<tr><th>漫画双页阅读</th><th>轻小说双栏阅读</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-08-comic-dual-page.jpg"><img src="screenshots/tablet/v1.2.0-08-comic-dual-page.jpg" width="450" alt="平板横屏漫画双页阅读、配页调整与进度条"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-09-novel-dual-page.jpg"><img src="screenshots/tablet/v1.2.0-09-novel-dual-page.jpg" width="450" alt="平板横屏轻小说双栏阅读"></a></td>
</tr>
<tr><th>首页</th><th>搜索与发现</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-14-home-top.jpg"><img src="screenshots/tablet/v1.2.0-14-home-top.jpg" width="450" alt="平板首页，展示漫画推荐、轻小说与热门更新"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-17-search-discover.jpg"><img src="screenshots/tablet/v1.2.0-17-search-discover.jpg" width="450" alt="平板搜索与发现页，支持按题材与类型筛选漫画"></a></td>
</tr>
</table>

<details>
<summary>更多平板截图 · 发现与排行、作品详情、书架与设置</summary>

#### 发现与排行

<table>
<tr><th>最新上架与排行</th><th>排行榜 · 男榜</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-14-home-rank.jpg"><img src="screenshots/tablet/v1.2.0-14-home-rank.jpg" width="450" alt="平板首页最新上架与排行榜分区"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-21-ranking-men.jpg"><img src="screenshots/tablet/v1.2.0-21-ranking-men.jpg" width="450" alt="平板漫画排行榜（男榜）与时间范围切换"></a></td>
</tr>
<tr><th>漫画专题</th><th>漫画推荐</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-18-comic-topics.jpg"><img src="screenshots/tablet/v1.2.0-18-comic-topics.jpg" width="450" alt="平板漫画专题列表"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-19-comic-recommendations.jpg"><img src="screenshots/tablet/v1.2.0-19-comic-recommendations.jpg" width="450" alt="平板三栏漫画推荐与简介"></a></td>
</tr>
</table>

#### 作品与阅读

<table>
<tr><th>漫画详情</th><th>本地阅读记录</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-15-comic-detail.jpg"><img src="screenshots/tablet/v1.2.0-15-comic-detail.jpg" width="450" alt="平板漫画详情页与多列章节列表"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-16-local-history.jpg"><img src="screenshots/tablet/v1.2.0-16-local-history.jpg" width="450" alt="平板本地记录页，展示漫画与轻小说阅读历史"></a></td>
</tr>
<tr><th>轻小说详情</th><th>轻小说目录</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-24-novel-detail.jpg"><img src="screenshots/tablet/v1.2.0-24-novel-detail.jpg" width="450" alt="平板轻小说详情页与分卷列表"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-24-novel-toc.jpg"><img src="screenshots/tablet/v1.2.0-24-novel-toc.jpg" width="450" alt="平板轻小说阅读时在侧边展开分卷与章节目录"></a></td>
</tr>
</table>

#### 下载、书架与设置

<table>
<tr><th>下载管理</th><th>书架</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-10-downloads.jpg"><img src="screenshots/tablet/v1.2.0-10-downloads.jpg" width="450" alt="平板下载管理页，展示任务进度与已下载作品"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-11-bookshelf.jpg"><img src="screenshots/tablet/v1.2.0-11-bookshelf.jpg" width="450" alt="平板漫画与轻小说书架"></a></td>
</tr>
<tr><th>书架筛选</th><th>我的</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-22-bookshelf-filter.jpg"><img src="screenshots/tablet/v1.2.0-22-bookshelf-filter.jpg" width="450" alt="平板书架按阅读状态多选筛选"></a></td>
  <td align="center"><a href="screenshots/tablet/v1.2.0-12-my-dark.jpg"><img src="screenshots/tablet/v1.2.0-12-my-dark.jpg" width="450" alt="平板深色模式个人页与设置入口"></a></td>
</tr>
</table>

<table>
<tr><th>阅读信息自定义</th></tr>
<tr>
  <td align="center"><a href="screenshots/tablet/v1.2.0-13-reading-info-preview.jpg"><img src="screenshots/tablet/v1.2.0-13-reading-info-preview.jpg" width="900" alt="平板全屏实时预览并调整阅读信息的颜色、字号与描边"></a></td>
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