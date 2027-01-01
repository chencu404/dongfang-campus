# 授权说明

## 代码

Copyright (C) 2026–2027 chencu404

本仓库的程序代码和文档以 [GNU 通用公共许可证第 3 版](LICENSE)（GPL-3.0-only）发布。可以使用、学习、修改和分发。分发原版或修改版时，需要同样以 GPL-3.0 提供完整的对应源码，保留版权声明，并说明做过哪些修改。程序按现状提供，不附带任何担保。

## 图片和名称

以下内容不在 GPL-3.0 的授权范围内：

- 应用形象、应用图标和校园背景，即 `android/res/drawable-nodpi/`、`android/res/drawable-xxxhdpi/`、`web/campus.svg` 和 `web/mark.svg`。
- `docs/images/` 中的图标和截图。

这些图片可以随本仓库原样保留，也可以用于自己编译和学习。发布修改版时，请换成自己的图片和应用名称，并使用自己的签名，避免被误认为本应用。

人物和校园背景由 AI 生成后再加工，形象以黑龙江东方学院校徽的颜色和图形为灵感，校园部分参考了学校公开的照片。学校名称和校徽的权利属于学校，本项目无权授权他人使用，也与学校没有隶属关系。

## 安装包中的开源组件

| 组件 | 版权 | 许可证 |
| --- | --- | --- |
| AndroidX、Jetpack Compose、WorkManager | The Android Open Source Project | Apache-2.0 |
| Kotlin、kotlinx.coroutines、kotlinx.serialization、JetBrains Annotations | JetBrains s.r.o. 及贡献者 | Apache-2.0 |
| OkHttp、Okio | Square, Inc. | Apache-2.0 |
| ZXing Core | ZXing authors | Apache-2.0 |
| Guava ListenableFuture | The Guava Authors | Apache-2.0 |
| JSpecify | The JSpecify Authors | Apache-2.0 |
| jsoup | Jonathan Hedley | MIT |
| Public Suffix List（随 OkHttp 附带） | Mozilla 及贡献者 | MPL-2.0 |

许可证全文在 `android/res/raw/`，应用内可以从「我的 → 开源许可」查看。Public Suffix List 的原始数据见 <https://publicsuffix.org/list/public_suffix_list.dat>，许可证见 <https://mozilla.org/MPL/2.0/>。仓库中的 Gradle Wrapper 使用 Apache-2.0。

## 参考

产品思路参考了 [NEWclass](https://github.com/adnogpu/newclass)（MIT），教务接口的分页格式参考了 [zfn_api](https://github.com/openschoolcn/zfn_api)（MPL-2.0）。本仓库没有包含它们的代码。
