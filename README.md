# 东方课表

面向黑龙江东方学院的非官方校园助手。参考 [NEWclass](https://github.com/adnogpu/newclass) 的功能思路，独立实现，使用独立的 Git 历史、图标和包名。

## 使用

- 首次启动显示示例课表。点「使用我的课表」建立个人课表，也可以直接导入。示例不会混入个人记录。
- 在「课表 → 导入课表」核对第一教学周的周一。预填日期 2026-08-24 对应 2026–2027 学年第一学期。其他学期需自行核对[学校校历](https://www.hljeu.edu.cn/jw/1511/list.htm)。
- Android 测试版可点「打开学校教务系统」，在学校网页自行登录，点顶部「个人课表」，选择学期，查询后切换到「列表」，点「读取列表」。核对数量、楼栋和时间后再确认导入。此流程尚未完成 Android 上的真实账号联调。
- 浏览器版打开 web/index.html。可在[教务系统](https://jw.hljeu.edu.cn/jwglxt/xtgl/login_slogin.html)首页点课表的「更多」，切到「列表」，从星期一开始复制列表，在导入页粘贴。如果校方调整页面、需要其他域名或校内网络，请使用粘贴或手动录入。
- 支持表格文本，列依次为课程名、星期（1–7）、开始节、结束节、周次、地点、教师、作息楼栋。最后三列可省略。分段周次包含英文逗号时用制表符分列。兼容部分正方 kbList JSON。
- 导入追加到当前课表，完全重复的记录会跳过。重新导入不会自动删除调课前的旧课。只维护一份个人课表，换学期前先备份。
- 课表按北京时间显示，支持单双周、分段周、冲突提示和考试安排。按[教务处上课时间表](https://www.hljeu.edu.cn/jw/2017/0508/c714a9015/page.htm)区分主楼与一教、二教。只显示楼号字母的地点默认按主楼处理，请手动核对第 3、4 节。
- 待办与考试需手动添加。目前无后台同步、成绩抓取或宿舍电量查询。

## 隐私

- 个人数据由本机 WebView 或浏览器的 localStorage 保存。网页与 Android 之间互不自动同步。卸载或清理数据前请在设置中导出备份，备份是明文。
- Android 使用单独的 WebView 访问教务系统，只允许学校教务主机上的 HTTPS 页面。应用不读取密码框、验证码和 Cookie。点「读取列表」时，仅从指定个人课表页面读取可见表格中星期标题开始的行。请关闭教务窗口以清除该应用 WebView 的 Cookie。
- 不要将个人课表、账号、登录凭据、备份、签名密钥、模拟器数据或本机路径提交到 Git。测试只使用虚构课程。

## 开发

Android Studio 打开仓库根目录，选择 JDK 17、Android SDK Platform 35 和 Build Tools 35.0.0。使用 Gradle Wrapper 8.11.1 和 Android Gradle Plugin 8.9.2。测试需要 Node.js 22+。本地 SDK 位置由 Android Studio 写入 local.properties，或设置 ANDROID_HOME。

~~~powershell
.\gradlew.bat :android:assembleDebug testCampus
.\gradlew.bat :android:lintDebug
node --test test/core.test.js
~~~

生成的测试包位于 android/build/outputs/apk/debug/android-debug.apk。连接开发虚拟设备后可用 Android Studio 的 Run 启动。仅向预期设备安装测试包。

- android/src/main/java 是原生宿主、学校网页隔离与按需导入。
- web 是今日、周课表、学习和校园界面，core.js 提供日期与导入逻辑。
- test 是不依赖学校账号的回归测试。
- 在 Windows 上运行 .\build.ps1 即可用 Gradle 一次完成构建、测试和 Lint 检查，并生成 out/dongfang-0.1.0.apk。
- 当前 APK 为开发签名，两台机器独立生成的测试签名一般不能互相覆盖安装。正式发布需另备发行签名。
