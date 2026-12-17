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
| Android 12 及以上 | 下载 APK。大多数手机和平板选 `arm64-v8a`，不确定时选 `universal` 通用包。 |
| Windows x64 | 下载 `setup.exe` 安装，或解压 `portable.zip` 直接运行。 |
| iOS 16 及以上 | 下载未签名的 `.ipa`，通过 SideStore 或 AltStore 签名安装。后台下载受系统调度限制，返回应用可继续。 |

Android 和 Windows 是主要测试平台，也提供[开发版下载](https://github.com/rchdliang/CopyManga_Neo/actions/workflows/cmp-release.yml?query=branch%3ACMP)；iOS 的常用基本功能已在真机上测试；
macOS 和 Linux 版极少/未经实机测试，安装包和构建方式见[其他平台构建说明](docs/BUILDING.md)。

## 界面截图

以下是 [1.1.3](https://github.com/rchdliang/CopyManga_Neo/releases/tag/v1.1.3)版本 的 Android 真机截图。

<table>
<tr><th>首页 · 标签黑名单与排行</th><th>作品详情</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-home.png"><img src="screenshots/cmp/android-tablet-home.png" width="450" alt="首页模糊命中黑名单的封面，男榜日榜在封面右上角标出名次"></a></td><td><a href="screenshots/cmp/android-tablet-detail.png"><img src="screenshots/cmp/android-tablet-detail.png" width="450" alt="《一拳超人》详情页展示继续阅读入口、题材和分组章节列表"></a></td></tr>
<tr><th>漫画双页阅读</th><th>轻小说双栏阅读</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-comic-reader.png"><img src="screenshots/cmp/android-tablet-comic-reader.png" width="450" alt="横屏并排显示《一拳超人》第一卷第 8–9 页，可调整配页或拖动底部进度条"></a></td><td><a href="screenshots/cmp/android-tablet-novel-reader.png"><img src="screenshots/cmp/android-tablet-novel-reader.png" width="450" alt="《十字架×王之证》第一卷左右双栏阅读，浮动工具栏显示章节、页码和进度"></a></td></tr>
<tr><th>下载任务与已下载作品</th><th>书架 · 排序</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-downloads.png"><img src="screenshots/cmp/android-tablet-downloads.png" width="450" alt="《一拳超人》正在下载第 104/205 张图片，波浪进度条显示 50%，下方列出已下载的小说和漫画"></a></td><td><a href="screenshots/cmp/android-tablet-bookshelf.png"><img src="screenshots/cmp/android-tablet-bookshelf.png" width="450" alt="漫画书架展开排序菜单，当前按阅读时间降序排列"></a></td></tr>
</table>

<details>
<summary>更多截图</summary>

<table>
<tr><th>我的</th><th>本地阅读记录</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-profile.png"><img src="screenshots/cmp/android-tablet-profile.png" width="450" alt="登录后的个人页提供阅读记录、标签黑名单、下载设置和存储入口"></a></td><td><a href="screenshots/cmp/android-tablet-local-history.png"><img src="screenshots/cmp/android-tablet-local-history.png" width="450" alt="本地历史同时展示小说读到的行数和漫画读到的页码，可按漫画或小说筛选"></a></td></tr>
<tr><th>搜索与筛选</th><th>专题</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-search.png"><img src="screenshots/cmp/android-tablet-search.png" width="450" alt="搜索页按冒险题材筛选漫画，以双列展示结果"></a></td><td><a href="screenshots/cmp/android-tablet-topics.png"><img src="screenshots/cmp/android-tablet-topics.png" width="450" alt="漫画专题按双栏展示各期推荐"></a></td></tr>
<tr><th>探索 · 漫画推荐</th><th>阅读信息</th></tr>
<tr><td><a href="screenshots/cmp/android-tablet-explore.png"><img src="screenshots/cmp/android-tablet-explore.png" width="450" alt="漫画推荐以三栏展示作品封面、题材和简介"></a></td><td><a href="screenshots/cmp/android-tablet-reading-info.png"><img src="screenshots/cmp/android-tablet-reading-info.png" width="450" alt="在漫画页上预览时间、电量、章节名和页码；当前选中页码，可调整位置、颜色、字号和描边"></a></td></tr>
</table>

### 轻小说 · 手机竖屏

<table>
<tr><th>章节目录</th><th>全书搜索</th><th>本卷插图</th></tr>
<tr><td align="center"><a href="screenshots/cmp/android-phone-novel-directory.png"><img src="screenshots/cmp/android-phone-novel-directory.png" width="280" alt="《沉默魔女的秘密》展开第一卷的章节目录，高亮当前阅读的章节"></a></td><td align="center"><a href="screenshots/cmp/android-phone-novel-search.png"><img src="screenshots/cmp/android-phone-novel-search.png" width="280" alt="在《沉默魔女的秘密》全书搜索“黑猫”，按卷和章节查看命中片段"></a></td><td align="center"><a href="screenshots/cmp/android-phone-novel-illustrations.png"><img src="screenshots/cmp/android-phone-novel-illustrations.png" width="280" alt="《沉默魔女的秘密》第一卷的 16 张插图以双列显示，可切换预览模糊或打包导出"></a></td></tr>
</table>

</details>

## 功能

- **探索与追更**　按作品、作者、汉化组或题材搜索，把漫画和轻小说加入书架，看更新、接着上次的位置读。
- **阅读漫画**　支持单页、双页和竖向连续阅读，可切换左右翻页方向，也能为某一章单独调整双页配对。部分设备支持锐化和实验性画质修复。
- **Android 鼠标与手写笔**　读漫画时可用鼠标滚轮翻页，右键打开阅读设置。用手写笔轻点页面两侧可翻页，轻点中央可呼出工具栏。
> 实测在小米平板6sp连接配套手写笔，可通过手写笔按键翻页。
- **阅读轻小说**　可滚动或分页阅读，调整字体和单双栏排版，搜索正文、添加书签和标注。
- **离线阅读与导出**　无限制下载，可暂停和继续。漫画支持保存单张图片，也可将章节导出为 ZIP 或 CBZ。
- **个性化与备份**　可切换深浅主题、将繁体文字转为简体。备份可勾选偏好设置、书签与标注、阅读记录、离线作品和账号登录状态，恢复时逐项选择合并或替换。
- **WebDAV 自动同步**　在「我的 → 存储与数据」连接同一可写目录，应用会在其中创建 `CopyManga Neo` 文件夹。切章、切卷或退出阅读器时同步阅读进度，书签、小说标注和书架阅读状态也可跨设备使用。所有偏好由各设备独立保存。

## 反馈与开发

遇到安装、阅读、下载或同步问题，可先查看 [FAQ](./docs/FAQ.md) 和[排查指南](./docs/TROUBLESHOOTING.md)。使用疑问和待排查的问题请发到 [Discussions Q&A](https://github.com/rchdliang/CopyManga_Neo/discussions/categories/q-a)。提交可复现的缺陷或功能建议时，请使用 [Issue 表单](https://github.com/rchdliang/CopyManga_Neo/issues/new/choose)。

开发环境、各平台构建和打包步骤见[构建说明](docs/BUILDING.md)。另有[架构说明](docs/ARCHITECTURE.md)、[画质修复说明](docs/READER-RESTORATION.md)和[备份范围](PERSISTENCE.md)。

## 项目与许可

本项目为 AI 辅助开发的个人学习和测试项目，与[拷貝漫畫](https://copy4000.com/)官方无关，不接受赞助。漫画、轻小说和截图中的作品内容归原作者及相关权利方所有。

项目代码采用 [GPL-3.0](LICENSE)。感谢 [fumiama/copymanga](https://github.com/fumiama/copymanga)、[OpenCC](https://github.com/BYVoid/OpenCC)、[Anime4K](https://github.com/bloc97/Anime4K) 和 [Vulkan-Headers](https://github.com/KhronosGroup/Vulkan-Headers)。轻小说阅读器的部分代码改编自 [Kixyu Book](https://github.com/kkyu9527/kixyubook)。第三方组件、词典和模型保留各自的版权与许可声明。