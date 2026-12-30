<p align="center">
  <img src="images/logo.png" alt="Dahuang-WVP" width="180">
</p>

<h1 align="center">Dahuang-WVP Server</h1>

<p align="center">
  基于 RuoYi 与 WVP 的国标视频管理平台 · <b>支持非标设备转国标级联</b> · 开箱即用 · 个人与企业免费商用 · 禁止转售
</p>

<p align="center">
  <img src="https://img.shields.io/badge/GB%2FT%2028181-2016%20%7C%202022-blue" alt="GB28181">
  <img src="https://img.shields.io/badge/ONVIF-Ver20-brightgreen" alt="ONVIF">
  <img src="https://img.shields.io/badge/ISUP-Ehome-orange" alt="ISUP">
  <img src="https://img.shields.io/badge/Spring%20Boot-2.7.18-6db33f" alt="Spring Boot">
  <img src="https://img.shields.io/badge/JDK-1.8-yellow" alt="JDK">
  <img src="https://img.shields.io/badge/License-Apache--2.0%20%2B%20Commons%20Clause-orange" alt="License">
</p>

---

## 目录

- [平台介绍](#平台介绍)
- [演示地址](#演示地址)
- [免安装版本](#免安装版本)
- [协议支持](#协议支持)
- [功能特性](#功能特性)
- [技术栈](#技术栈)
- [模块说明](#模块说明)
- [快速开始](#快速开始)
- [演示效果图](#演示效果图)
- [交流群](#QQ交流群)
- [授权协议](#授权协议)
- [特别致谢](#特别致谢)

## 平台介绍

Dahuang-WVP 致力于面向安防视频联网场景的统一视频接入与管理平台。国标协议支持 GB/T 28181-2016，兼容 2022 版视频平台；集成 [ZLMediaKit](https://github.com/ZLMediaKit/ZLMediaKit) 提供媒体处理能力。目标是让视频接入更容易部署、更便于运维，也更容易定位问题。

平台以标准国标协议为主干，同时兼容主流厂商私有协议，对外提供统一 API，服务于上层业务系统。数据库支持 MySQL、PostgreSQL、人大金仓 KingbaseES V9、达梦8，并提供 SQLite 版本用于开箱即用的快速验证。

**🔥 非标设备转国标级联**：ONVIF、大华等非国标设备无需更换、无需额外网关，自定义 20 位国标编码与国标信息后即可纳入 GB28181 级联，向上级平台提供实时点播、云台控制、预置位、聚焦与录像查询，让存量非标设备一步融入国标体系。

-前端代码地址：https://gitee.com/yunluxianju/dahuang-wvp-web.git

-后端代码地址：https://gitee.com/yunluxianju/dahuang-wvp

-使用文档：https://my.feishu.cn/wiki/VAAgwKRMkiMJ2dkBIWDcu7HKneb?from=from_copylink

-欢迎有硬件设备的朋友或者公司提供门禁道闸抓拍以及分析盒子等设备，我们免费集成进行对接！！！！

-欢迎有硬件设备的朋友或者公司提供门禁道闸抓拍以及分析盒子等设备，我们免费集成进行对接！！！！

-欢迎有硬件设备的朋友或者公司提供门禁道闸抓拍以及分析盒子等设备，我们免费集成进行对接！！！！


## 演示地址

| 端 | 地址 | 账号 | 密码 |
| --- | --- | --- | --- |
| Web 端 | https://wvp.zgdahuan.com:28081/ | `admin` | `Dhwvp@2026` |
| 移动端 | https://wvp.zgdahuan.com:28081/h5/#/ | `admin` | `Dhwvp@2026` |

## 免安装版本

| 平台 | 下载地址 | 提取码 |
| --- | --- | :---: |
| Windows | [百度网盘](https://pan.baidu.com/s/1sQxZfxQZZc9V2cPUmUY5CQ?pwd=yef3) | `yef3` |
| Linux | [百度网盘](https://pan.baidu.com/s/1sACrz8eVY5PBByBf2nx9cQ?pwd=b2yb) | `b2yb` |

## 协议支持

| 协议 | 版本 / 方式 | 开源 | 状态 | 说明                                                              |
| --- | --- | :---: | :---: |-----------------------------------------------------------------|
| GB28181 | 2016 / 2022 | ✅ 开源 | ✅ 完整支持 | 国标级联、点播、云台、回放、订阅通知                                              |
| ONVIF | Ver 2.0 / 1.0 | ✅ 开源 | ✅ 完整支持 | 设备发现、PTZ 控制、事件订阅；Ver20 优先，Ver10 自动降级                            |
| 海康威视 | ISUP / Ehome | ❌ 未开源 | ✅ 完整支持 | 支持预览、回放、云台、预置位、语音对讲、报警接收、国标级联 使用场景海康智能相机 报警无法接收等问题              |
| 海康综合安防平台 | iSecure Center（OpenAPI） | ❌ 未开源 | ⚠️ 未测试 | 平台级 AK/SK 对接，设备/通道同步、在线状态、预览、回放、云台、预置位，使用场景部分综合安防平台没有购买国标级联不想付费的 |
| 大华 | NetSDK | ❌ 未开源 | ✅ 完整支持 | 设备主动注册，预览、云台、聚焦、预置位、时间同步、报警接收，使用场景大华智能相机 报警无法接收等问题              |
| TP-LINK 商用云平台 | 开放接口（AK/SK） | ❌ 未开源 | ✅ 完整支持 | 设备/通道同步、在线状态、预览、回放、云台、预置位                                       |
| 萤石云 | 开放平台（appKey / appSecret） | ❌ 未开源 | ✅ 已测试 | 设备/通道同步、在线状态、预览、回放、云台 |
| 推流 / 拉流代理 | RTSP / RTMP 等 | ✅ 开源 | ✅ 完整支持 | 推流设备与拉流代理统一纳管，复用预览与云端录像                                         |

**规划中**：宇视 SDK、天地伟业 SDK、乐橙。

> ⚠️ 未测试：对应模块已完成对接开发，尚未在真实设备 / 平台环境中验证。

> ❌ 未开源：海康威视 ISUP/Ehome、海康综合安防平台、大华 NetSDK、TP-LINK 商用云平台、萤石云仅在闭源 Pro 版提供，开源仓不包含对应模块。

## 功能特性

### 设备接入

- 集成 Web 管理界面，开箱即用
- 跨平台服务，一次编译多端部署
- 支持 GB28181 设备接入，兼容 2016 与 2022 版视频平台
- 支持 ONVIF、海康 ISUP/Ehome、海康综合安防平台、大华 NetSDK、TP-LINK 商用云平台、萤石云及推流/拉流代理接入
- 接入路数无限制，能接入多少设备只取决于服务器性能
- 支持平台对接接入与国标级联，可同时级联到多个上级平台
- **非标设备转国标级联**：ONVIF、大华等非国标设备配置自定义国标编码与国标信息后即可纳入 GB28181 级联，免更换、免网关，存量设备直接对接上级国标平台

### 实时预览

- 支持 RTSP、RTMP、HTTP-FLV、Websocket-FLV、HLS 多种流地址输出
- 支持通过一个流地址直接观看摄像头，无需登录、无需调用任何接口
- 支持主码流与子码流切换
- 支持播放 H264 与 H265
- 支持检索、通道筛选与通道子目录查询


### 云台与对讲

- 云台控制，控制设备转向、拉近、拉远
- 预置位查询、设置与调用
- 语音对讲

### 录像与回放

- 查询 NVR/IPC 上的录像与播放，支持指定时间播放与下载
- 云端录像：推流、代理、国标视频均可录制到云端服务器，支持预览与下载
- 支持录像计划，按设定时间段对通道进行录制
- 支持流媒体节点集群与负载均衡

### 订阅与报警

- 支持订阅与通知方法
- 移动位置订阅、通知处理、查询与地图显示
- 报警事件订阅与通知处理，支持向前端实时推送报警信息
- 设备目录订阅与通知处理

### 国标级联

- 🔥 **非标设备转国标级联**：ONVIF、大华等非国标通道支持自定义国标编码与国标信息，直接纳入上级平台目录，支持实时点播、云台控制、预置位、聚焦与录像查询
- 国标通道向上级联，WEB 端直接添加上级平台
- 注册、心跳保活、通道选择与通道推送
- 上级平台点播、云台控制、状态查询、信息查询、远程启动
- 支持目录订阅与通知
- 支持非国标设备转国标级联


### 电子地图

- 支持展示通道位置，并在地图上直接修改通道位置
- 提供高德天地图常见地图引擎均可直接展示


## 技术栈

| 层次 | 选型 |
| --- | --- |
| 前端 | Vue 2、Element-UI、ECharts |
| 后端 | Spring Boot 2.7.18、Spring Security、MyBatis-Plus、Druid |
| 中间件 | Redis（缓存）、JWT（认证）、Quartz（调度） |
| 媒体 | ZLMediaKit |
| 数据库 | MySQL / PostgreSQL / 人大金仓 KingbaseES V9 / 达梦 / SQLite |

## 模块说明

| 模块 | 职责 |
| --- | --- |
| `ruoyi-admin` | 启动模块与 Web 入口 |
| `ruoyi-framework` | 框架核心，安全、拦截、数据源 |
| `ruoyi-system` | 系统管理，用户、角色、菜单、字典 |
| `ruoyi-common` | 公共组件与工具 |
| `ruoyi-wvp` | 国标 GB28181 信令与业务 |
| `ruoyi-media` | 媒体服务对接与流管理 |
| `ruoyi-onvif` | ONVIF 设备接入 |
| `ruoyi-isup` | 海康 ISUP / Ehome 接入 |
| `ruoyi-hikisc` | 海康综合安防平台（iSecure Center）对接 |
| `ruoyi-tplink` | TP-LINK 商用云平台对接 |
| `ruoyi-ezviz` | 萤石云平台对接 |
| `ruoyi-dahua` | 大华 NetSDK 接入 |
| `ruoyi-alarms` | 报警管理 |
| `ruoyi-quartz` | 定时任务 |
| `ruoyi-generator` | 代码生成器 |

## 快速开始

### 环境要求

| 依赖 | 版本 |
| --- | --- |
| JDK | 1.8 |
| Maven | 3.6+ |
| Redis | 5.0+ |
| ZLMediaKit | 建议使用配套版本 |


## 演示效果图

### 基础版功能

| | |
| :---: | :---: |
| <img src="images/mvp1.png" width="440"> | <img src="images/mvp2.png" width="440"> |
| <img src="images/mvp3.png" width="440"> | <img src="images/mvp4.png" width="440"> |
| <img src="images/mvp5.png" width="440"> | <img src="images/mvp6.png" width="440"> |
| <img src="images/mvp7.png" width="440"> | <img src="images/mvp8.png" width="440"> |
| <img src="images/mvp9.png" width="440"> | <img src="images/mvp10.png" width="440"> |

### Pro 版功能

| | |
| :---: | :---: |
| <img src="images/mvp-pro15.png" width="440"> | <img src="images/mvp-pro16.png" width="440"> |
| <img src="images/mvp-pro17.png" width="440"> | <img src="images/mvp-pro18.png" width="440"> |

### 移动端

| | |
| :---: | :---: |
| <img src="images/app-1.png" width="220"> | <img src="images/app-2.png" width="220"> |
| <img src="images/app-3.png" width="220"> | <img src="images/app-4.png" width="220"> |
| <img src="images/app-5.png" width="220"> | <img src="images/app-6.png" width="220"> |

## QQ交流群

<p align="center">
  <img src="images/qq.png" alt="QQ 群" width="360">
</p>

## 授权协议

本项目自有代码采用 **Apache-2.0 + Commons Clause** 协议（详见 [LICENSE](LICENSE)）：

- **个人与企业免费商用**：个人、企业及各类组织可免费使用、复制、修改、二次开发，包括内部业务使用及基于本软件的定制实施服务，无需支付授权费。
- **禁止转售**：不得将本软件或其修改版作为商品出售、出租、贴牌转售，不得以售卖源码、安装包、授权码等方式牟利。
- 二次分发时须保留本协议及版权声明，并一并声明本项目所依赖的第三方库协议。

本项目基于 RuoYi（MIT）与 WVP 等开源项目，上游版权与许可声明保留在 LICENSE 的 Upstream Notices 中。项目中零散使用了部分第三方开源代码，商用前请自行评估并替换或剔除；因使用本项目产生的商业纠纷或侵权行为与本项目及开发者无关，风险由使用者自行承担。

## 特别致谢

- [夏楚](https://github.com/xia-chu) — 开源了出色的流媒体服务框架 ZLMediaKit
- [WVP](https://github.com/648540858/wvp-GB28181-pro) — 开源了出色的国标服务器框架
- [若依](https://ruoyi.vip/) — 开源了高效的快速开发框架
- [公安县泉姒禾网络科技工作室](https://gitee.com/xiaochemgzi/RuoYi-Wvp.git) — 开源 WVP 集成方案
