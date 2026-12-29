# 东方课表 · Android 原生版

面向黑龙江东方学院学生的独立第三方应用。参考 [NEWclass](https://github.com/adnogpu/newclass) 的产品思路，使用自己的代码、图标、仓库和提交历史。与学校及参考项目无隶属关系。

本分支 `feature/native-campus` 提供 Kotlin 与 Jetpack Compose 版 0.2.0。`main` 保留 0.1.0 原型。原生版包名为 `io.github.chencu404.dongfang.nativeapp`，可以和原型同时安装。两者独立存储，旧版个人课表和待办不会自动迁移。仓库中的 `web/` 仍可作为原型单独运行，不打包到原生应用。

## 开始使用

1. 首次可点「先看示例课表」离线体验今日安排和周课表。示例采用虚构课程，不写入个人记录。
2. 使用本人学号和密码，点「登录并同步课表」。学校要求图片验证码时由本人填写。需要短信、协议确认、账号恢复等操作时，先通过「登录帮助」进入[学校教务系统](https://jw.hljeu.edu.cn/jwglxt/xtgl/login_slogin.html)处理，再回到应用重新登录。浏览器登录状态不会自动传入应用。
3. 登录成功后立即读取教务系统当前选中学期的个人课表。点击课程查看周次、教室、教师和上课时间。点击周课表中的日期可查看当天安排。
4. 在「我的」里可以立即同步、关闭自动同步、校准第 1 周周一或退出并清除本机记录。换账号前先退出。退出只清除应用本机数据。

## 验证情况

2026-12-29，在 Android 15 官方 Pixel 6 模拟器上使用 0.2.0 试用包完成一次本人账号联调。账号持有人在原生界面自行登录，确认首次同步成功，课程和周次与教务系统一致。Android 已登记要求联网的后台任务，首次最短等待时间约 6 小时。该次验证未覆盖完整的 6 小时后台周期，也未覆盖其他账号、其他学期或不同手机厂商的后台限制。

21 项本地单元测试、6 项 Android 设备测试和 1 项公开登录入口检查通过。异常响应、会话过期、并发刷新和开关取消等场景采用虚构数据验证。首次使用请和学校个人课表核对学期、课程、周次及调课情况。

## 同步与离线使用

- 登录页、今日安排、周课表和账号页均由 Compose 绘制。应用直接使用学校 HTTPS 服务，解析表单、学期选项和个人课表数据，不运行网页脚本。仅主动选择「学校教务入口」时打开外部浏览器。
- 自动同步默认开启。登录成功后即使未开启此选项也会同步一次。开启后，回到前台距上次尝试满 30 分钟会检查更新。网络异常后等待 1 分钟即可在下次回到前台时再次尝试。手动刷新可以随时发起。
- [WorkManager](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work) 在有网络时安排约每 6 小时一次的后台任务，执行时间受 Android 省电和后台限制影响。任务只复用已有会话。登录失效后停止自动同步，保留上次成功的课表，待本人重新登录。
- 同步失败、已有课程但本次为空、字段格式异常、学号或学期不一致时，不覆盖旧课表。请检查页面上方的提示及「我的」中的上次成功时间。
- 使用北京时间，支持单双周、分段周、冲突提示和第 1 至 10 节。优先采用教务页面校历，已记录 2026–2027 学年第一学期的首周周一为 2026-08-24。其余学期缺少校历时显示推算提示，可按[学校校历](https://www.hljeu.edu.cn/jw/1511/list.htm)手动校准。
- 作息参考[教务处上课时间表](https://www.hljeu.edu.cn/jw/2017/0508/c714a9015/page.htm)。一教、二教第 3、4 节按对应作息显示。未识别出楼栋时默认按主楼处理。具体课程以学校安排为准。

## 数据与接口

客户端仅向 `https://jw.hljeu.edu.cn/jwglxt/` 内的同源 HTTPS 地址请求数据，不设中转服务器。学校公开登录页提供表单和公钥。应用按校方表单处理登录，遇到无法识别的确认步骤会停止提交。自动任务不会重复提交密码、代填验证码或替用户同意协议。

应用适配的是学校教务前端使用的请求格式。个人课表入口为在校内学生页面确认的 `N2151`，课表查询格式参考[正方兼容资料](https://github.com/openschoolcn/zfn_api/blob/main/zfn_api.py)。没有校方提供的稳定开放 API 保证，学校调整后可能需要更新适配器。

密码和验证码只在登录过程中使用，应用不持久化密码。会话、学号、个人课表和校准设置通过 [Android Keystore](https://developer.android.com/privacy-and-security/keystore) 管理的 AES-GCM 密钥加密，原子写入应用私有免备份目录。旧版的浏览器存储不会被读取。清除数据或卸载后无法从应用恢复离线副本。

反馈问题只需提供出错步骤和应用内提示。请勿发送密码、验证码、Cookie、完整请求、个人课表或未脱敏截图。

## 构建与测试

用 Android Studio 打开仓库根目录。使用 JDK 17、Android SDK Platform 35、Build Tools 35.0.0、Gradle Wrapper 8.11.1、AGP 8.9.2 和 Kotlin 2.1.21。最低 Android 8.0（API 26）。SDK 路径通过 `local.properties` 或 `ANDROID_HOME` 指定。旧版网页的回归测试需要 Node.js 22 或更新版本。

~~~powershell
# Windows 本地试用包、单元测试、两种构建的 Lint 以及旧版回归测试
.\build.ps1

# 仅开发和测试 Android
.\gradlew.bat :android:assembleDebug :android:testDebugUnitTest :android:lintDebug
.\gradlew.bat :android:assembleDebugAndroidTest
~~~

`out/dongfang-native-0.2.0.apk` 是关闭调试的本地开发签名试用包，未使用正式发行签名。Android Studio 的 Run 默认使用 debug 变体。换开发机时，签名不同的包不能直接覆盖安装。签名密钥、APK、个人数据和本机配置均不应提交。

设备测试建议使用专用的 Android 官方模拟器。通过 Android Studio 运行 `NativeFlowTest`、`DeviceVaultTest` 和 `PeriodicSyncTest`，覆盖虚构登录、示例模式、过期离线、开关、退出、系统密钥读写与后台任务约束。`PublicLoginTest` 默认跳过，显式传入 instrumentation 参数 `campusProbe=true` 后仅请求公开登录材料，不提交表单。

- `android/src/main/java/io/github/chencu404/dongfang/portal/` 负责受限网络访问、表单适配和课表解析。
- `data/` 负责加密存储、同步串行化和保留上次有效数据。
- `model/` 负责课表、校历和错误分类，`ui/` 提供 Compose 界面。
- `android/src/test/` 包含独立的本地 HTTPS 模拟测试与解析、同步测试，`android/src/androidTest/` 包含 Android 设备测试。
