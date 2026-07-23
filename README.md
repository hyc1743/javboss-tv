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

### 服务端准备：让 Windows 桌面版允许局域网访问

JavBoss 电脑版默认只监听 `127.0.0.1`（仅本机浏览器可访问），电视无法连接。
启动时加 `-addr 0.0.0.0:8655` 参数即可放行局域网访问：

1. **打开 cmd**：在 javboss.exe 所在文件夹的地址栏输入 `cmd` 回车，
   会直接以该目录为工作目录打开命令行窗口
   （也可以 `Win+R` 输入 `cmd` 后用 `cd /d 目录路径` 切换过去）
2. **输入启动命令**：

   ```
   javboss.exe -addr 0.0.0.0:8655
   ```

   技巧：把 javboss.exe 直接拖进 cmd 窗口会自动填入完整路径，
   再在末尾补上参数回车即可，例如：

   ```
   C:\Apps\JavBoss\javboss.exe -addr 0.0.0.0:8655
   ```

3. **放行防火墙**：首次启动若弹出 Windows 防火墙提示，勾选"专用网络"并允许访问；
   若没有弹窗，手动添加：设置 → Windows Defender 防火墙 → 高级设置 →
   入站规则 → 新建规则 → 端口 → TCP 8655 → 允许连接
4. **查看电脑 IP**:cmd 里运行 `ipconfig`，找到"IPv4 地址"（如 `192.168.1.10`）
5. **登录客户端**：电视与电脑连同一局域网，在登录页填服务器地址
   `http://192.168.1.10:8655` 和网页版登录密码

注意事项：

- cmd 窗口需保持打开，关闭窗口即停止服务；如需常驻可建一个快捷方式，
  把参数写进快捷方式的"目标"栏，再配任务计划程序开机启动
- 端口以 JavBoss 的 `config.toml` 里的 `port` 为准（默认 8655）；
  `-addr` 参数只决定监听地址，改过 `config.toml` 端口的话登录地址也要对应改
- 播放走的是服务端 HTTP 流（direct / HLS），与电脑上的 mpv 无关，
  不影响网页版继续用 mpv 播放
- 服务暴露到局域网后，知道密码的人才能访问，请设置强密码

## License

[GPL-3.0](LICENSE)，与原项目 JavBoss 保持一致。
本客户端为独立作品，仅通过 HTTP API 与 JavBoss 服务端通信，不包含其代码。
