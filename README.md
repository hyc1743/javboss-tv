# JavBoss TV

[JavBoss](https://github.com/Solr159/JavBoss) 的第三方 Android TV 客户端（学习项目）。
通过 JavBoss 服务端的 REST API 获取数据，用适合遥控器操作的界面重新呈现。

> 本项目与 JavBoss 官方无关，仅调用其自托管服务端的 HTTP API。

## 功能

- **登录**：服务器地址 + 密码，会话 Cookie 本地持久化（服务端会话 14 天有效）；
  地址可省略协议头（自动补 `http://`）
- **作品库**（默认首页，对齐网页版 JAV 库的浏览方式）
  - 子页签：作品 / 演员 / 片商 / 系列
  - 筛选（按钮触发的顶部下滑浮层，对齐网页版的弹出卡片交互）：
    番号前缀、标签多选、单体、随机（种子翻页稳定）
  - 排序：加入时间/番号/时长/发行时间/播放次数，当前方式显示反向选项
  - 演员排序：作品数/加入时间/年龄/身高/胸围/罩杯
  - 点演员/片商/系列卡片 → 回作品页签按对应实体过滤，可一键清除
- **视频墙**：服务端原始视频列表，16:9 缩略图网格
- **搜索**：顶栏搜索按钮触发下滑输入框，按页签搜索不同对象
- **详情页**：对齐网页版 JavDetailModal —— 封面、识别码（有码/无码徽章）、
  发行日期、时长、片商、系列、演员、标签、视频截图
- **播放**：Media3 ExoPlayer 硬解，优先服务端 preferred 源（direct 直流，支持
  Range 拖动），播放失败自动 fallback 到 HLS 转码流
- **TV 交互细节**
  - 所有网格支持遥控器瀑布翻页
  - 输入框均为"卡片激活"模式：焦点经过不弹键盘，按确认键才进入编辑态
  - 从详情页返回时，焦点精确恢复到之前点开的卡片
  - 浮层用 Dialog 承载，焦点不会漏到背景

## 架构

单模块，手动 DI（`AppContainer`），data / ui 分层：

```
data/
  SessionManager        DataStore 持久化（服务器地址 + Cookie 头）
  api/SessionCookieJar  内存 CookieJar，OkHttp / Coil / ExoPlayer 共享
  api/ApiClient         Retrofit 工厂（base URL 运行时确定，变化时重建）
  api/JavBossApi        与服务端 Gin 路由对应的接口定义
  api/dto/              kotlinx.serialization DTO（ignoreUnknownKeys，向前兼容）
  AuthRepository / VideoRepository
ui/
  login/                登录页（TvTextField 卡片激活输入框）
  home/                 视频墙
  javlib/               作品库（作品/演员/片商/系列四个子页签 + 筛选浮层）
  detail/               详情页
  player/               播放页（direct → HLS 自动降级）
  components/           FilterChip / TopBar / 浮层 / TvTextField 等共用组件
navigation/NavGraph     Compose Navigation，login → home → detail → player
```

技术栈：Kotlin + Jetpack Compose（androidx.tv:tv-material）+ Media3 + Retrofit +
kotlinx.serialization + Coil3 + DataStore。minSdk 26，compileSdk 35。

## 构建

1. 安装 Android Studio（任意近期版本），首次启动让它装齐 Android SDK
2. 用 Android Studio 打开本目录，等待 Gradle Sync 完成
   （首次会下载 Gradle 8.9 和全部依赖；网络受限可给 Studio 配代理：
   Settings → Appearance & Behavior → System Settings → HTTP Proxy）
3. 构建 APK：
   - 图形界面：Build → Build App Bundle(s) / APK(s) → Build APK(s)
   - 命令行：`gradlew.bat assembleDebug`（Windows）/ `./gradlew assembleDebug`
4. 产物在 `app/build/outputs/apk/debug/app-debug.apk`，
   拷贝到电视（U 盘 / adb install / 局域网传输）安装即可

## 使用

首次打开进入登录页，填写服务器地址（JavBoss 容器地址，如
`http://192.168.1.10:17654`）和部署时设置的密码。电视需与服务器网络可达。

服务端开启登录时，所有接口（含封面图、视频流）都需要会话 Cookie，客户端自动处理。

## 已知取舍（学习项目，刻意保持简单）

- 未用 Hilt：手动 DI 便于看清依赖关系
- 未用 Paging3：手写 offset 分页 + `distinctBy` 去重，逻辑直白
- 网格用 compose.foundation 的 `LazyVerticalGrid` 而非 tv-foundation 的
  `TvLazyVerticalGrid`（后者仍是 alpha；后续可替换体验更完整的 TV 焦点行为）
- 服务端 API 无版本号，服务端升级后若接口变化需跟随适配
- `LoginViewModel` 中有作者自用的默认服务器地址/密码， fork 后请改成自己的

## License

[GPL-3.0](LICENSE)，与原项目 JavBoss 保持一致。
本客户端为独立作品，仅通过 HTTP API 与 JavBoss 服务端通信，不包含其代码。
