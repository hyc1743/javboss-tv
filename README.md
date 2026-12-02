# JavBoss TV

[JavBoss](https://github.com/Solr159/JavBoss) 的第三方 Android TV 客户端（学习项目）。
通过 JavBoss 服务端的 REST API 获取数据，用适合遥控器操作的界面重新呈现。

> 本项目与 JavBoss 官方无关，仅调用其自托管服务端的 HTTP API。

## 功能

- **登录**：服务器地址 + 密码，会话 Cookie 本地持久化（服务端会话 14 天有效）；
  地址可省略协议头（自动补 `http://`）；顶栏"⏻ 退出"可主动登出
  （通知服务端销毁会话并清空本地 Cookie）
- **作品库**（默认首页，对齐网页版 JAV 库的浏览方式，适配 JavBoss v2.1.6+ / main）
  - 子页签：作品 / 演员 / 片商 / 系列 / 收藏（支持作品、演员、片商、系列四类收藏夹）
  - 筛选（按钮触发的顶部下滑浮层，联动 `/jav/filter-options` 动态计数）：
    番号前缀、标签多选（支持标签分类与简体优先）、影片类型（有码/无码/未知）、
    演员人数（单体/多人/无演员）、喜爱度评分、随机（种子翻页稳定）
  - 排序：加入时间/番号/时长/发行时间/观看时长/喜爱度，当前方式显示反向选项
  - 演员：支持全量 8 项排序（作品数/加入时间/年龄/身高/胸围/臀围/腰围/罩杯）与身材范围筛选
  - 显示对齐服务端 `/config`：支持中文译名（标题/系列）、简体标签、封面竖图裁剪位置
  - 点演员/片商/系列/收藏夹卡片 → 回对应页签过滤，可一键清除
- **视频墙**：服务端原始视频列表，16:9 缩略图网格，支持排序（含观看时长与随机）、目录/子目录浏览、视频标签筛选与隐藏已识别 JAV
- **搜索**：顶栏搜索按钮触发下滑输入框，按页签搜索不同对象
- **详情页**：对齐网页版 JavDetailModal（直连 `/jav/items/{id}`）—— 封面、识别码（有码/无码/未知三态徽章）、
  中文译名与原标题、发行日期、时长、观看时长、喜爱度评分编辑、片商、系列、演员、标签、
  多文件切换、官方样品图（支持按需拉取与全屏预览）、视频截图
- **播放**：Media3 ExoPlayer 硬解优先，支持 direct → HLS 降级与 libVLC 兜底（含 HLS 代理重写）；
  支持 `location_id` 精确定位播放文件、观看时长会话自动上报（`/playback-sessions`）、
  服务端字幕自动/手动获取与偏移调整（`/subtitles/resolve` & `/subtitle-settings`）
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
kotlinx.serialization + Coil3 + DataStore。minSdk 23，compileSdk 35。

### 投影仪专项优化（极米 Z6X 等）

- **架构与系统兼容**：`minSdk 23` 覆盖 Android 6.0+ 全部固件；极米 Z6X（初代/NEW/Pro/第五代）默认运行 **32 位 GMUI/INUI 系统**，优先安装 `app-armeabi-v7a-release.apk`（若不确定则选 `universal`）。
- **遥控器免菜单键操作**：极米系统常拦截物理菜单键，全屏播放时按 **`上键`** 直接打开播放设置，按 **`下键`** 呼出并聚焦控制栏（左右/确认操作按钮，返回键先收起），**`左/右键`** 快进退，**`确认键`** 暂停/播放。
- **小内存/小存储与 1080P 画质**：Coil `RGB_565` 半内存解码 + 48MB 磁盘缓存封顶 + 局域网 20MB 缓冲上限；播放设置支持手动切换「直连原画 / HLS 转码」及 HLS 清晰度（默认 1080P 匹配 Z6X 原生分辨率，兼顾画质与流畅度）。
- **投影大屏观感**：沉浸式全屏隐藏系统栏、白字黑描边大号字幕（底部 8% 留白避开梯形裁切）、作品库 5 列 / 视频墙 4 列 + 高亮白边焦点提示。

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

### 服务端准备：让 Windows 桌面版允许局域网访问

JavBoss 电脑版默认只允许本机访问，电视需要先开启局域网访问。请按所用
JavBoss 版本选择下面的方式。

#### v1.9.0 及之后：在全局设置中开启（推荐）

1. 在电脑浏览器打开 JavBoss，进入“全局设置”。
2. 开启“允许局域网访问”。
3. 按页面提示重启 JavBoss。
4. 首次启动若弹出 Windows 防火墙提示，勾选“专用网络”并允许访问。

#### v1.9.0 之前：使用启动参数开启

旧版没有上述设置项时，启动 JavBoss 时加上 `-addr 0.0.0.0:8655`：

1. **打开 cmd**：在 `javboss.exe` 所在文件夹的地址栏输入 `cmd` 回车，
   会直接以该目录为工作目录打开命令行窗口。
2. **输入启动命令**：

   ```
   javboss.exe -addr 0.0.0.0:8655
   ```

   也可以把 `javboss.exe` 直接拖进 cmd 窗口以填入完整路径，再在末尾补上参数：

   ```
   C:\Apps\JavBoss\javboss.exe -addr 0.0.0.0:8655
   ```

3. **放行防火墙**：首次启动若弹出 Windows 防火墙提示，勾选“专用网络”并允许访问；
   若没有弹窗，手动添加：设置 → Windows Defender 防火墙 → 高级设置 →
   入站规则 → 新建规则 → 端口 → TCP 8655 → 允许连接。

#### 连接电视

1. 在 cmd 中运行 `ipconfig`，找到电脑的“IPv4 地址”（如 `192.168.1.10`）。
2. 让电视与电脑连接同一局域网；在登录页填入
   `http://192.168.1.10:8655` 和网页版登录密码。

注意事项：

- 使用旧版启动参数时，cmd 窗口需保持打开；关闭窗口即停止服务。如需常驻，
  可建一个快捷方式，把参数写进快捷方式的“目标”栏，再配任务计划程序开机启动
- 端口以 JavBoss 的 `config.toml` 里的 `port` 为准（默认 8655）；旧版的
  `-addr` 参数只决定监听地址，改过端口时电视登录地址也要对应修改
- 播放走的是服务端 HTTP 流（direct / HLS），与电脑上的 mpv 无关，
  不影响网页版继续用 mpv 播放
- 服务暴露到局域网后，知道密码的人才能访问，请设置强密码

## License

[GPL-3.0](LICENSE)，与原项目 JavBoss 保持一致。
本客户端为独立作品，仅通过 HTTP API 与 JavBoss 服务端通信，不包含其代码。
