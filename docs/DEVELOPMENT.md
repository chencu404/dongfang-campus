# 东方课表开发文档

[使用说明](../README.md)　[更新日志](../CHANGELOG.md)　[开发计划](../ROADMAP.md)

原生应用在 `android/`，包名为 `io.github.chencu404.dongfang.nativeapp`。`web/` 是 0.1.0 网页原型，可作为网页单独运行，不打包到原生应用，数据也不会自动迁移。

## 构建与测试

用 Android Studio 打开仓库根目录。使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0、Gradle Wrapper 8.11.1、AGP 8.9.2 和 Kotlin 2.1.21。最低 Android 8.0（API 26）。SDK 路径通过 `local.properties` 或 `ANDROID_HOME` 指定。旧版网页的回归测试需要 Node.js 22 或更新版本。

~~~powershell
# Windows 安装包、单元测试、Lint 以及旧版回归测试，结果在 out/
.\build.ps1

# 仅开发和测试 Android
.\gradlew.bat :android:assembleDebug :android:testDebugUnitTest :android:lintDebug
.\gradlew.bat :android:assembleDebugAndroidTest
~~~

正式版使用专用签名。密钥放在 `.keys/release.jks`，密码等信息放在 `.keys/release.properties`，两者都不提交。请另外备份这两个文件，丢失后无法再发布能覆盖安装的更新。没有正式密钥时，`build.ps1` 改为生成 `preview` 试用包，使用本地开发签名并关闭调试。Android Studio 的 Run 默认使用 debug 变体。签名不同的包不能互相覆盖安装。

`.keys/release.properties` 的格式：

~~~properties
storeFile=.keys/release.jks
keyAlias=密钥别名
password=密钥库与密钥共用的密码
~~~

设备测试建议使用专用的 Android 官方模拟器。通过 Android Studio 运行 `NativeFlowTest`、`DeviceToolsTest`、`DeviceVaultTest` 和 `PeriodicSyncTest`，覆盖虚构登录、示例模式、成绩搜索与隐藏、考场详情、切换学期、过期离线、开关、退出、系统密钥读写与后台任务约束。`PublicLoginTest` 默认跳过，显式传入 instrumentation 参数 `campusProbe=true` 后仅请求公开登录材料，不提交表单。

`preview` 试用包支持通过 Android 系统诊断命令查看同步状态。显式传入 `--sync-health` 仅返回本机固定的成功、空列表、异常或未查询状态码，不发起新查询、不包含个人字段或记录数量。正式构建不提供此项检查。

- `android/src/main/java/io/github/chencu404/dongfang/portal/` 负责受限网络访问、表单适配及课表、成绩和考试解析。
- `data/` 负责加密存储、同步串行化和保留上次有效数据。
- `model/` 负责课表、个人内容、校历和错误分类，`ui/` 提供 Compose 界面。
- `tools/` 负责导出、分享、备份、天气和诊断，`widget/` 提供桌面组件。
- `android/src/test/` 包含独立的本地 HTTPS 模拟测试与解析、同步测试，`android/src/androidTest/` 包含 Android 设备测试。

## 同步与离线使用

- 登录页、今日安排、周课表、成绩、考试和账号页均由 Compose 绘制。应用直接使用学校 HTTPS 服务，解析表单、学期选项和个人教务数据，不运行网页脚本。仅在「登录帮助」中主动选择「打开学校教务入口」时打开外部浏览器。
- 自动同步默认开启。登录成功后即使未开启此选项也会同步一次。开启后，回到前台距上次尝试满 30 分钟会检查更新。网络异常后等待 1 分钟即可在下次回到前台时再次尝试。手动刷新可以随时发起。
- [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) 在有网络时安排约每 6 小时一次的后台任务，执行时间受 Android 省电和后台限制影响。任务只复用已有会话。登录失效后停止自动同步，保留上次同步成功的课表、成绩和考试安排，待本人重新登录。
- 同步后课程有变动时，页面上方会提示并列出详情。如果课程明显变少，会先暂存新结果并继续显示旧课表，由本人核对后决定是否替换。
- 同步失败、已有课程但本次为空、字段格式异常、学号或学期不一致时，不覆盖旧课表。请检查页面上方的提示及「我的」中的上次成功时间。
- 使用北京时间，支持单双周、分段周、冲突提示和第 1 至 10 节。优先采用教务页面校历，已记录 2026–2027 学年第一学期的首周周一为 2026-08-24。其余学期缺少校历时显示推算提示，可按[学校校历](https://www.hljeu.edu.cn/jw/1511/list.htm)手动校准。
- 作息参考[教务处上课时间表](https://www.hljeu.edu.cn/jw/2017/0508/c714a9015/page.htm)。一教、二教第 3、4 节按对应作息显示。未识别出楼栋时默认按主楼处理。具体课程以学校安排为准。

## 数据与接口

教务数据仅向 `https://jw.hljeu.edu.cn/jwglxt/` 内的同源 HTTPS 地址请求，不设中转服务器。天气默认关闭，开启后向 [Open-Meteo](https://open-meteo.com/) 发送学校所在区域的固定坐标，不使用手机定位，也不附带个人信息。学校公开登录页提供表单和公钥。应用按校方表单处理登录，遇到无法识别的确认步骤会停止提交。自动任务不会重复提交密码、代填验证码或替用户同意协议。

应用适配的是学校教务前端使用的请求格式。个人课表入口为在校内学生页面确认的 `N2151`。本人成绩和考试采用限定的学生查询路径与学校菜单信息，分页格式参考[正方兼容资料](https://github.com/openschoolcn/zfn_api/blob/main/zfn_api.py)。没有校方提供的稳定开放 API 保证，学校调整后可能需要更新适配器。

密码和验证码只在登录过程中使用，应用不持久化密码。会话、学号、个人课表、成绩、考试安排和校准设置通过 [Android Keystore](https://developer.android.com/privacy-and-security/keystore) 管理的 AES-GCM 密钥加密，原子写入应用私有免备份目录。个人课程、备注和待办用同样方式按账号分别加密。待办附件和背景图片保存在应用私有目录，未另行加密。旧版的浏览器存储不会被读取。清除数据或卸载后无法从应用恢复离线副本。

反馈问题只需提供出错步骤和应用内提示。请勿发送密码、验证码、Cookie、完整请求、个人记录或未脱敏截图。

## 验证记录

2026-12-30，1.0.0 的 77 项单元测试、28 项设备测试、7 项网页原型回归和 Lint 检查通过，均使用虚构数据。设备测试运行 debug 变体。正式安装包在 Android 15 模拟器上全新安装，启动后可以进入示例并打开各页面，并确认不能覆盖旧签名的试用包。正式包没有用真实账号登录过，也没有在真机上验证。

2026-12-30，1.0.0-rc.2 的 77 项单元测试、28 项设备测试和 Lint 检查通过，均使用虚构数据。新界面在 Android 15 模拟器上按手机和平板尺寸、深浅两种外观及放大的字体检查过，还没有在真机上验证。以下为早期版本的联调记录。

2026-12-29，在 Android 15 官方 Pixel 6 模拟器上使用 0.2.0 试用包完成一次本人账号联调。账号持有人在原生界面自行登录，确认首次同步成功，课程和周次与教务系统一致。Android 已登记要求联网的后台任务，首次最短等待时间约 6 小时。该次验证未覆盖完整的 6 小时后台周期，也未覆盖其他账号、其他学期或不同手机厂商的后台限制。

2026-12-29，在 Android 15 官方 Pixel 6 模拟器上用 0.3.0 原位升级 0.2.0，系统确认包名及签名一致。此前本人账号已验证原生登录、个人课表及周次。升级后，试用包状态检查确认本学期成绩接口返回记录，考试接口返回有效空列表。仅核对了同步状态，未比对真实分数，也未验证真实非空考场与座位。会话过期后仍保留缓存。

0.3.0 发布时有 34 项原生单元测试、10 项 Android 设备测试通过。本地 HTTPS 模拟服务和虚构数据覆盖正常与空响应、分页中断、旧版缓存迁移、补考、考场和座位、权限限制、过期中断、成绩隐藏及加密存储。首次使用和参加考试前，请与学校教务系统核对。
