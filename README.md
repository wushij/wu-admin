<div align="center">

# 🛡️ Admin Platform · Wu-Admin

### 企业级后台管理系统 · 全链路国密安全 · PC + 移动端一体 · AI 运维赋能

[![GitHub Repo](https://img.shields.io/badge/GitHub-wushij%2Fwu--admin-181717?style=flat-square&logo=github)](https://github.com/wushij/wu-admin)
[![Gitee Repo](https://img.shields.io/badge/Gitee-wusj17%2Fwu--admin-C71D23?style=flat-square&logo=gitee)](https://gitee.com/wusj17/wu-admin)
[![Online Demo](https://img.shields.io/badge/Demo-wushij.com-0078D4?style=flat-square&logo=googlechrome)](https://wushij.com)
[![Version](https://img.shields.io/badge/Version-2.0.1-6366F1?style=flat-square)](README.md)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.16-6DB33F?style=flat-square&logo=springboot)](https://spring.io/projects/spring-boot)
[![JDK](https://img.shields.io/badge/JDK-17-ED8B00?style=flat-square&logo=openjdk)](https://openjdk.org)
[![MyBatis Plus](https://img.shields.io/badge/MyBatis%20Plus-3.5.18-1B6B93?style=flat-square)](https://baomidou.com)
[![Sa-Token](https://img.shields.io/badge/Sa--Token-1.46.0-2E9E5B?style=flat-square)](https://sa-token.cc)
[![Vue 3](https://img.shields.io/badge/Vue-3.5.44-4FC08D?style=flat-square&logo=vuedotjs)](https://vuejs.org)
[![TypeScript](https://img.shields.io/badge/TypeScript-6.0.3-3178C6?style=flat-square&logo=typescript)](https://www.typescriptlang.org)
[![Vite](https://img.shields.io/badge/Vite-8.3.5-646CFF?style=flat-square&logo=vite)](https://vite.dev)
[![Element Plus](https://img.shields.io/badge/Element%20Plus-2.14.7-409EFF?style=flat-square)](https://element-plus.org)
[![uni-app](https://img.shields.io/badge/uni--app-3.0-2B9939?style=flat-square)](https://uniapp.dcloud.net.cn)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?style=flat-square&logo=mysql)](https://www.mysql.com)
[![Redis](https://img.shields.io/badge/Redis-7.4-DC382D?style=flat-square&logo=redis)](https://redis.io)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg?style=flat-square)](LICENSE)

<p align="center">
  <a href="https://github.com/wushij/wu-admin"><b>🔗 GitHub</b></a> &nbsp;•&nbsp;
  <a href="https://gitee.com/wusj17/wu-admin"><b>🔴 Gitee</b></a> &nbsp;•&nbsp;
  <a href="https://wushij.com"><b>🌐 在线演示</b></a> &nbsp;•&nbsp;
  <a href="https://app.wushij.com"><b>📱 移动端 H5</b></a> &nbsp;•&nbsp;
  <a href="#-全链路国密安全体系"><b>🔐 安全体系</b></a> &nbsp;•&nbsp;
  <a href="#-核心功能与界面一览"><b>✨ 核心功能与界面</b></a> &nbsp;•&nbsp;
  <a href="#-快速开始"><b>🚀 快速开始</b></a> &nbsp;•&nbsp;
  <a href="#-系统架构"><b>🏗 系统架构</b></a>
</p>

</div>

---

**Admin Platform（Wu-Admin）** 是一套基于 **Vue 3 + Spring Boot 3** 的企业级全栈后台管理系统，配套 **uni-app 移动端（H5 / 微信小程序）**。系统采用前后端同构的模块化单体与 DDD 分层架构，内置 **SM2 / HMAC-SM3 / SM4-GCM 全链路国密加密与防重放安全防线**、**8 套亮/暗高定视觉主题皮肤**、**多引擎对象存储**、**企业 IM**、**AI 运维（多模型接入 + 向量知识库 + 联网与工具调用）**、**系统监控大屏**、**工单审批** 与 **微信/支付宝支付**，开箱即用并已生产部署运行。

> 🔗 **在线体验**：PC 端 <https://wushij.com> · 移动端 H5 <https://app.wushij.com> · 体验账号 `zhangsan` / `admin123`（具体以演示库为准）

---

## 目录

- [🔐 全链路国密安全体系](#-全链路国密安全体系)
  - [登录入口](#登录入口)
  - [安全风控中心](#安全风控中心)
- [✨ 核心功能与界面一览](#-核心功能与界面一览)
  - [1. 可视化工作台与视觉主题皮肤](#1-可视化工作台与视觉主题皮肤)
  - [2. 系统配置与组织权限隔离](#2-系统配置与组织权限隔离)
  - [3. 系统监控大屏与可观测运维](#3-系统监控大屏与可观测运维)
  - [4. 多引擎文件存储与统一回收中心](#4-多引擎文件存储与统一回收中心)
  - [5. 企业 IM 即时通讯与消息中枢](#5-企业-im-即时通讯与消息中枢)
  - [6. AI 运维与智能体基建](#6-ai-运维与智能体基建)
  - [7. 跨端移动端 uni-app](#7-跨端移动端-uni-app)
  - [8. 业务流程与开发工具](#8-业务流程与开发工具)
- [🏗 技术栈](#-技术栈)
- [🖥 系统架构](#-系统架构)
- [🚀 快速开始](#-快速开始)
- [📁 目录结构](#-目录结构)
- [⚙ 配置说明](#-配置说明)
- [🔗 源码仓库](#-源码仓库)
- [📜 开源协议](#-开源协议)

---

## 🔐 全链路国密安全体系

安全是 Wu-Admin 的核心基座，从接口传输、身份凭据、口令散列、落库密文到反爬门禁构建了完整的国密合规防线：

- **国密 SM2 非对称加密与动态会话信封**：登录/改密等敏感凭据默认由服务端下发的 SM2 公钥加密传输（`sm2:` 前缀 C1C3C2 密文），私钥仅存服务端、支持密钥版本轮换；客户端在内存闭包内生成的临时会话密钥亦通过 SM2 信封安全协商（`Sm2EnvelopeService`），F5 刷新自动重新协商，密钥永不落盘。
- **国密 SM4-GCM 全链路报文加密**：支持对 API 请求载荷与响应报文执行标准 **SM4-GCM（AEAD）** 认证加密（`IV[12] + Ciphertext + Tag[16]`），严格遵循 **Fail-Closed** 策略——认证 Tag 校验失败即拒绝请求，不做 CBC/ECB 降级。
- **HMAC-SM3 数字签名 + 时间戳与防重放**：通过 `X-Timestamp`（5 分钟滑动时间窗）、`X-Nonce`（Redis 查重一次性随机数防重放）与 `X-Signature`（`HMAC-SM3` 对请求签名，`Encrypt-then-Sign`）构建防篡改、防过期、防重放防线。
- **PBKDF2-HMAC-SM3 口令散列与字段级透明加密**：用户口令采用标准国密 **PBKDF2-HMAC-SM3**（`Sm3PasswordEncoder` v2，16 字节随机盐 + 150,000 轮迭代，配登录防时序枚举占位散列）存储，无缝兼容存量 v1 与 BCrypt 口令并在登录成功时静默升级；敏感业务字段通过 `Sm4TypeHandler` 自动加密落库，结合 `BlindIndexService` 盲索引支持密文精确检索。
- **多层显式门禁与动态风控闭环**：`AntiBotGateFilter`（全路径 IP 封禁、爬虫 UA 拦截、蜜罐诱饵与行为风险评分自动封禁）、`CsrfOriginFilter`（写操作 Origin/Referer 同源校验）与 `RequestRateLimitFilter`（Redis 滑动窗口限流），全面防御 CSRF 与暴力探测。

### 登录入口

![PC 登录界面](screenshots/pc-login.png)

> **3D 星空地球与双模式认证**：支持账号 / 邮箱双模式登录、图形验证码与行为轨迹滑块验证码、记住我与防爆破锁定；前端口令提交自动启用服务端下发的 SM2 公钥加密传输，后端校验签发 `httpOnly Cookie` 会话。

### 安全风控中心

![PC 安全风控中心](screenshots/pc-security.png)

> **全链路攻防可观测闭环**：实时聚合今日拦截、爬虫嗅探、重放攻击、蜜罐命中与自动封禁统计；支持查看每条拦截事件的客户端 IP、触发规则、请求端点与风险分增幅（默认 80 分封禁 1 小时、120 分封禁 24 小时），并可在风险主体面板一键拉黑或解封。

---

## ✨ 核心功能与界面一览

### 1. 可视化工作台与视觉主题皮肤

#### 运营工作台

![PC 工作台界面](screenshots/pc-dashboard.png)

> **多维指标看板与业务联动**：基于单 SQL 聚合 + Redis 2 分钟缓存构建十维核心运营指标（用户、在线数、菜单、定时任务、文件存储、待我审批、待处理工单、角色、部门、岗位），集成常用快捷入口与系统健康状态总览。

#### 视觉主题皮肤体系

![PC 视觉主题皮肤选择](screenshots/pc-theme.png)

> **5 亮 + 3 暗夜高定视觉皮肤**：内置 5 款纸感亮色皮肤（北欧极简蓝、瑞士学术白、松石实验室、暖金讲堂、暮紫画廊）与 3 款暗夜专属皮肤（黑曜极光、极客终端夜、黑曜鎏金），支持亮色 / 暗黑 / 跟随系统模式智能配对、自定义品牌主色及平滑过渡动效。

---

### 2. 系统配置与组织权限隔离

![PC 系统配置](screenshots/pc-system-config.png)

> **12 组运行参数可视化热更新与组织权限隔离**：
> - 集中维护基础信息、会话令牌（Sa-Token 1～720 小时）、多引擎文件存储、接口限流、登录/注册认证、第三方 OAuth、微信/支付宝支付、阿里云/腾讯云短信、多服务商 SMTP 邮件、国密安全开关与 AI / 联网搜索配置，Redis + DB 双写即改即生效。
> - 配套五维 RBAC（用户 → 角色 → 菜单 → 部门 → 岗位）与五级组织数据范围（全部 / 自定义部门 / 本部门 / 本部门及以下 / 仅本人），服务层统一按可见部门集合过滤数据。

---

### 3. 系统监控大屏与可观测运维

![PC 服务监控](screenshots/pc-server-monitor.png)

> **全栈实时监控与动态任务调度**：
> - **服务与缓存监控**：Actuator + JMX 实时采集 CPU、JVM 堆内存、物理内存、磁盘峰值与主机服务状态，配合 ECharts 趋势图（`sessionStorage` 保留点位，刷新不丢）；Redis 监控展示内存 / QPS / 命中率 / 连接数与安全键管理。
> - **API 统计、在线用户与定时任务**：AOP 采集经 Redis 队列每 10 秒批量落库并支持 Excel/CSV 导出；在线用户集成 `ip2region` 归属地解析与一键强退；Quartz 可视化调度内置 7 项定时清理任务，具备超管全局轮询与请求防堆叠机制。

---

### 4. 多引擎文件存储与统一回收中心

![PC 文件管理](screenshots/pc-file-list.png)

> **统一多引擎对象存储与 12 类回收站**：
> - `RoutingFileStorageService` 支持 **本地磁盘 / MinIO / 腾讯云 COS / 阿里云 OSS** 四引擎热切换，保存前自动执行连通性测试、失败回滚。
> - `sys_file` 记录文件历史引擎与 Bucket，读取优先当前引擎、未命中跨引擎自动回退，删除按历史引擎精确路由；`/api/storage/files/{bucket}/**` 提供图片直出与音视频 Range 断点续传，配合涵盖 **12 类软删数据** 的统一回收中心一键还原或彻底清理。

---

### 5. 企业 IM 即时通讯与消息中枢

![PC 企业 IM](screenshots/pc-im.png)

> **实时加密 WebSocket 通讯与消息触达**：
> - 支持私聊与群聊、文本/图片/文件/表情发送与 50 条分页历史；具备 **2 分钟内消息实时撤回**、`@` 提及成员强提醒、私聊「正在输入…」感知及联系人在线状态（`presence`）实时同步。
> - 企业群支持群主转让、成员禁言/移除、群公告置顶推送与消息免打扰（`@我` 与群公告始终提醒）；顶栏联动工单/审批业务消息与系统公告，点击直达单据。

---

### 6. AI 运维与智能体基建

![PC AI 模型配置](screenshots/pc-ai-model.png)

> **企业级多协议 AI 基建与全局流式助手**：
> - **多模型纳管与密钥保护**：基于策略模式统一接入 DeepSeek / Kimi / GLM / 自定义 OpenAI 兼容网关及 Anthropic Messages 协议，集中管理**对话模型**与**向量（Embedding）模型**，API Key 经国密 **SM4-GCM** 加密存储（列表仅掩码回显），支持一键连通性测试。
> - **多知识库与混合 RAG 检索**：支持多知识库隔离，通过 PDFBox 3.0 与 Apache POI 5.3 自动解析 PDF / Office / Markdown 文档并切片，融合向量相似度检索（余弦索引）与全文检索召回，提供片段预览与检索演练。
> - **联网检索与 Function Calling**：聚合 Tavily 与自定义搜索引擎实现实时联网问答与引用溯源；内置工具执行器支持查询待办数量、在线用户、登录统计、最新公告与联网搜索。
> - **流式悬浮助手**：全局右下角 `AiWuAssistant` 基于 `SseEmitter` 增量渲染 Markdown、KaTeX 公式、Mermaid 流程图与思维链步骤，支持上传文档附件问答与按用户/角色配额管控。

---

### 7. 跨端移动端 uni-app

<table align="center">
  <tr>
    <td align="center" width="320">
      <img src="screenshots/mobile-home.png" alt="移动端首页" width="250" />
      <br />
      <sub><b>移动端首页</b> · 核心经营指标、最近登录动态与同款 AI 悬浮助手入口</sub>
    </td>
    <td align="center" width="320">
      <img src="screenshots/mobile-mine.png" alt="移动端我的界面" width="250" />
      <br />
      <sub><b>移动端「我的」</b> · 账号安全状态、资料头像编辑、短信换绑手机与消息中心聚合</sub>
    </td>
  </tr>
</table>

> - **安全与接口同源对齐**：与 PC 端共用 `/api` 接口体系，同步实现 **SM2 口令加密、SM4-GCM 报文加解密、HMAC-SM3 签名防重放、滑块/图形验证码** 与加密 WebSocket 连接。
> - **全场景移动办公**：支持 H5 浅栈导航与刷新返回条、IM 表情键盘及 `visualViewport` 高度自适应、工单审批、支付查单与原路退款、服务器/缓存/在线用户/定时任务监控、安全风控与同款 AI 助手（含 H5 Markdown + KaTeX 渲染）。

---

### 8. 业务流程与开发工具

| 能力域 | 核心实现 |
|--------|----------|
| **流程中心** | **工单系统**（创建 → 指派 → 处理 → 关闭全生命周期，支持评论附件与通知）+ **审批流引擎**（请假/采购/报销/用印/合同/通用及注册自动审核，状态机 + 领域事件驱动） |
| **开发工具** | **Velocity 代码生成器**（表结构导入 → 字段配置 → 一键生成前后端代码并预览新建/覆盖差异、ZIP 下载或直写项目建菜单）+ **Knife4j / OpenAPI 3** 接口文档 + **EasyExcel 4** 全量/筛选双格式导出 |
| **支付与消息** | **微信支付 APIv3（Native）+ 支付宝 SDK**（分单位存储、回调幂等、乐观锁、测试订单与原路退款）+ **阿里云/腾讯云短信** + **SMTP 邮件（HTML 卡片与发信回执）** + **ip2region 离线 IP 解析** |

---

## 🏗 技术栈

**后端（Spring Boot 3）**
- Spring Boot **3.5.16** · JDK **17** · Sa-Token **1.46.0**（登录态 + `@RequirePermission` AOP 细粒度鉴权）
- MyBatis Plus **3.5.18** · Druid **1.2.28** · Flyway（已引入，当前关闭自动迁移）· Redis **7.4** + Redisson **3.52.0**
- BouncyCastle **1.86**（SM2 / HMAC-SM3 / SM3-KDF / SM4-GCM 国密算法全栈支撑）
- MinIO Java SDK **9.0.4**（S3 兼容通道支持 MinIO / 阿里云 OSS / 腾讯云 COS）· OkHttp **5.5.1**
- Apache PDFBox **3.0.2** · Apache POI **5.3.0**（AI 知识库与对话附件 PDF/Office 文档正文解析）
- Quartz · Knife4j **4.5.0** + Springdoc **2.10.0** · ArchUnit **1.5.1**（架构依赖守卫）
- 微信支付 Java SDK **0.2.17** · 支付宝 SDK **4.40.1061** · 阿里云/腾讯云短信 · Hutool **5.8.48** · EasyExcel **4.0.3** · ip2region **3.3.7**

**PC 前端（Vue 3 + TypeScript）**
- Vue **3.5.44** + Composition API + TypeScript **6.0.3** + Vite **8.3.5**
- Pinia **4.1.0** · Vue Router **5.4.0** · Element Plus **2.14.7**
- ECharts **6.1.0** · Three.js **0.187.0** · tsparticles **4.5.1**
- sm-crypto **0.5.8**（前端 SM2/SM3/SM4）· markdown-it **15.0.3** + highlight.js **11.12.0** + KaTeX **0.19.1** + Mermaid **12.3.0** + DOMPurify **3.5.0**

**移动端（uni-app）**
- uni-app **3.0**（Vue **3.5.44**）· uv-ui **1.1.20** · Pinia **4.1.0** · luch-request **4.0.0**
- sm-crypto **0.5.8** · markdown-it **15.0.3** · highlight.js **11.12.0** · KaTeX **0.19.1** · Three.js **0.187.0**

**运行时与测试**
- MySQL **8.0** · Redis **7.4** · Node.js **24+** · Maven **3.6+**
- Vitest **5**（PC 前端）· Vitest **2**（移动端）· JUnit **5** + Mockito + ArchUnit（后端）

---

## 🖥 系统架构

```
┌────────────────┐            ┌──────────────────────┐
│  浏览器 / H5    │   HTTPS    │       Nginx           │
│  wushij.com    │ ────────►  │ 反向代理 / 静态资源    │
│ app.wushij.com │            │ gzip / 缓存 / 限流     │
└────────────────┘            └──────────┬───────────┘
                                         │ /api
                                         ▼
                              ┌──────────────────┐
                              │   Spring Boot    │
                              │   :8080 (/api)   │
                              │  ┌─────────────┐ │
                              │  │ Filter Chain │ │
                              │  │ AntiBot 风控 │ │
                              │  │ CsrfOrigin   │ │
                              │  │ ApiSecurity  │ │
                              │  │ RateLimit    │ │
                              │  │ SaTokenAuth  │ │
                              │  │ DataScope    │ │
                              │  │ Controller   │ │
                              │  │ ↓            │ │
                              │  │ Service / App│ │
                              │  │ ↓            │ │
                              │  │ Mapper       │ │
                              │  └─────────────┘ │
                              └──┬───────────┬───┬─────────────┐
                                 │           │   │
                                 ▼           ▼   ▼
                          ┌──────────┐ ┌──────────┐ ┌────────────────────────┐
                          │  MySQL   │ │  Redis   │ │ 对象存储（可热切换）     │
                          │ wu-admin │ │  db=1    │ │ local / MinIO / OSS/COS │
                          └──────────┘ └──────────┘ └────────────────────────┘
```

| 维度 | 说明 |
|------|------|
| **分层约定** | `platform/*`、`business/*` → `framework` → `common`；模块间仅通过 `api/` 契约通信（ArchUnit 强制守护） |
| **安全链** | `AuthorizationQueryFilter` → `SecurityHeadersFilter` → `AntiBotGateFilter`（全路径封禁/UA/蜜罐/行为识别）→ `CsrfOriginFilter`（写方法同源校验）→ `ApiSecurityFilter`（`X-Timestamp` / `X-Nonce` / `HMAC-SM3` / `SM4-GCM`）→ `RequestRateLimitFilter`（Redis 滑动窗口）→ `SaTokenAuthenticationFilter` → `RequirePermissionAspect` → `GlobalExceptionHandler` |
| **组织隔离** | 登录用户 → 角色 `data_scope` → 可见部门集合 → 用户/组织/文件/工单/审批/日志列表统一过滤；超管不受限制 |
| **文件存储** | `RoutingFileStorageService` 统一门面（local/MinIO/OSS/COS），写走当前引擎、读跨引擎回退、删按历史引擎；`StorageFileController` 统一流式输出 |
| **Nginx 限流** | 认证 15r/s+burst=10 / 通用 API 50r/s+burst=20 / 文件 100r/s+burst=200 |
| **性能要点** | Async 线程池 (8/32/500) · Druid max-active=50 · 在线心跳 45s 节流 · 工作台单 SQL 聚合 + Redis 2min 缓存 · 监控 in-flight 防堆叠 · API 日志 10s 批量落库 · AI 上下文缓存 10min |

---

## 🚀 快速开始

### 环境要求

| 软件 | 版本 | 说明 |
|------|------|------|
| Node.js | 24+ | PC 前端 & uni-app |
| JDK | 17 | 后端 |
| Maven | 3.6+ | 后端构建 |
| MySQL | 8.0 | 本地库名 `wu-admin`，生产 `wuadmin` |
| Redis | 7.4 | database 1 |

### 1. 初始化数据库

当前 `spring.flyway.enabled: false`，启动过程不执行任何 DDL，表结构由 `sql/` 目录脚本手工初始化：

```bash
# 1）创建空库
mysql -u root -p -e "CREATE DATABASE \`wu-admin\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# 2）导入基线（本地开发用 dev，生产用 prod）
mysql -u root -p wu-admin < sql/admin_platform_dev.sql
# 生产环境：
# mysql -u wuadmin -p wuadmin < sql/admin_platform_prod.sql
```

| 场景 | 行为 |
| --- | --- |
| 全新空库 | 手工导入 `sql/admin_platform_dev.sql`（本地）或 `sql/admin_platform_prod.sql`（生产），各含 48 张表与初始数据 |
| 已有库升级 | 按编号顺序执行 `sql/migration/` 下尚未执行过的增量脚本 |
| 后续结构变更 | 在 `sql/migration/` 新增 `addNN_xxx.sql`，发布时手工执行 |

> `backend/src/main/resources/db/migration/` 下的 Flyway 脚本当前仅作历史归档，不会被自动执行；如需改为启动自动迁移，把 `application.yml` 中的 `spring.flyway.enabled` 改回 `true`，并确认数据库账号具备 `performance_schema.user_variables_by_thread` 的 SELECT 权限。

### 2. 启动 Redis

`127.0.0.1:6379`，database **1**。本地 dev 无密码；生产配置见 `application-prod.yml`。

### 3. 启动后端（8080）

```powershell
# 本地开发（dev profile，库 wu-admin，无密 Redis）
cd backend
$env:SPRING_PROFILES_ACTIVE='dev'
mvn spring-boot:run -DskipTests

# 生产（prod，库 wuadmin，口令与国密密钥由 config/application-prod.yml 或环境变量提供）
mvn spring-boot:run -DskipTests
# 或打包：mvn clean package -DskipTests → java -jar backend.jar
```

### 4. 启动 PC 前端（3000）

```powershell
cd frontend
npm install
npm run dev
```

访问：**http://localhost:3000**

### 5. 启动移动端 H5（5174，可选）

```powershell
cd uniapp
npm install
npm run dev:h5
```

浏览器访问：**http://localhost:5174**

### 默认账号

| 用户名 | 密码 | 角色 |
|--------|------|------|
| `admin` | `admin123` | 超级管理员 |
| `zhangsan` | `admin123` | 普通用户 |

### 开发与连接补充

| 项 | 说明 |
|----|------|
| **本地 MySQL** | 默认 `root` / `root`，库名 `wu-admin`（`application-dev.yml`） |
| **默认组织** | 内置「总公司 / 研发部 / 运营部」，普通用户默认数据范围为「本部门及以下」 |
| **存储引擎** | 默认 `local`（`./data/uploads`）；可在「系统配置 → 文件存储」切换 MinIO / COS / OSS，保存前执行连通性测试 |
| **文件访问** | 新文件统一走 `/api/storage/files/{bucket}/**`（GET 公开，支持 Range）；历史本地文件仍可走 `/api/files/**` |
| **ip2region.xdb** | IP 归属地库（约 10MB），放 `backend/src/main/resources/ip2region/`（仓库 git 忽略）；缺失时公网 IP 解析显示「未知」 |
| **API 文档（开发）** | <http://localhost:3000/doc.html>（Vite 代理到后端 8080；生产默认关闭） |
| **WebSocket** | `wss://域名/api/ws/message`（PC 走 httpOnly Cookie，H5/小程序通过 `?Authorization=<token>` 鉴权） |
| **CI 范围** | `.github/workflows/ci.yml` 在 `main`/`master` 的 push 与 PR 上自动运行后端 `mvn test`、PC 前端 `typecheck/test/lint/check:modules` 及移动端全链路检查与双端构建 |

---

## 📁 目录结构

```
wu-admin/
├── .github/workflows/ci.yml       # GitHub Actions CI（mvn test + typecheck/test/lint/架构守卫）
├── screenshots/                   # README 展示界面截图资源
├── backend/                       # Spring Boot 后端
│   ├── pom.xml
│   ├── data/                      # 本地开发态上传与数据目录（git 忽略）
│   └── src/
│       ├── main/java/com/admin/server/
│       │   ├── WuAdminApplication.java  # Spring Boot 启动主入口
│       │   ├── common/            # 通用层：CommonResult、PageParam、PageResult、异常定义（零业务依赖）
│       │   ├── framework/         # 技术基础设施层（安全链、MyBatis、Redis、存储、Web、WebSocket、Quartz、导出）
│       │   │   ├── security/      # SM2/HMAC-SM3/SM4-GCM、SM3-KDF、盲索引、AntiBotGate/CsrfOrigin/ApiSecurity/RateLimit
│       │   │   ├── storage/       # 多引擎存储路由门面（local / MinIO / COS / OSS）与流式访问
│       │   │   └── ...            # config / export / log / mybatis / openapi / quartz / redis / web / websocket
│       │   ├── platform/          # 平台底座（6 个上下文，模块间只走 api/ 契约）
│       │   │   ├── iam/           # 用户/角色/菜单/部门/岗位/字典/认证
│       │   │   ├── config/        # 系统配置/登录日志/工作台
│       │   │   ├── security/      # 风控/蜜罐/安全事件/密钥版本
│       │   │   ├── messaging/     # 站内信/公告/企业 IM/短信/邮件
│       │   │   ├── support/       # 文件/代码生成/定时任务/监控/操作日志/回收站/导出
│       │   │   └── assistant/     # AI 对话/多知识库/向量检索/联网聚合检索/Function Calling 工具调用
│       │   ├── business/          # 业务域（独立 api 契约 + DDD 分层）
│       │   │   ├── workorder/     # 工单 + 审批（聚合根/领域事件/状态机）
│       │   │   └── payment/       # 支付订单 + 退款（金额分单位/回调幂等/乐观锁）
│       │   └── shared/            # 共享内核（AggregateRoot/ValueObject/DomainEvent）
│       ├── main/resources/
│       │   ├── application.yml / application-dev.yml / application-prod.yml
│       │   ├── db/migration/      # Flyway 迁移脚本（当前仅归档，未自动执行）
│       │   └── templates/         # Velocity 代码生成模板
│       └── test/java/             # JUnit 5 + ArchUnit 单元测试
├── frontend/                      # Vue 3 + TypeScript PC 前端
│   ├── public/ / tests/ / vite.config.ts / package.json
│   └── src/
│       ├── main.ts                # 极薄启动入口（转发至 app/bootstrap）
│       ├── app/                   # 组合根：bootstrap、路由聚合、布局壳、全局错误页、插件
│       ├── platform/              # 6 个平台底座（iam / config / security / messaging / support / assistant）
│       ├── business/              # 业务域（workorder / payment）
│       ├── shared/                # 9 个共享能力域（contracts/http/security/session/site 8 套主题/ws/ui/utils/styles）
│       └── assets/                # 主题图与静态资源
├── uniapp/                        # uni-app 移动端（Vue 3 + Pinia + TS，H5 / 微信小程序）
│   ├── scripts/check-modules.mjs  # 架构守卫（R1~R15：模块边界/路由/分包/循环依赖）
│   ├── tests/ / pages.json / manifest.json / vite.config.ts / package.json
│   └── src/
│       ├── app/                   # 组合根：bootstrap（模块自注册）/ router / layouts / 4 Tab 门户
│       ├── platform/              # 6 个平台底座（与后端、PC 端同名同层）
│       ├── business/              # 2 个业务域（workorder / payment）
│       ├── shared/                # 16 个共享能力域（L0~L5 严格单向无环）
│       └── custom-tab-bar/        # 微信原生自定义 TabBar
├── scripts/                       # 生产环境自动化部署脚本（deploy-backend.sh / deploy-frontend.sh）
├── sql/                           # 数据库快照脚本（admin_platform_dev.sql / admin_platform_prod.sql）
└── data/                          # 本地开发态上传与数据目录（git 忽略）
```

### 后端包分层与模块边界约定

后端采用 **「模块化单体 + 轻量 DDD」**：

- `platform/*`、`business/*` → `framework` → `common`，严格单向；`framework` / `common` 禁止反向依赖业务。
- `platform` 六个上下文之间、`business` 模块之间，以及 `business/*` → `platform/*` 均只能通过对方 `api/` 契约通信，禁止直连内部实现或 PO。
- 模块内部按复杂程度划分三档建模规范：`platform/*` 采用「分层不建模」、`business/payment` 采用「轻量端口」、`business/workorder` 采用「完整 DDD（聚合根/值对象/领域事件/仓储接口/After-Commit 事件发布）」。
- 以上约束由 `ModuleDependencyTest.java` 使用 ArchUnit 强制校验，CI 中 `mvn test` 失败即阻断合并。

### 前端与移动端纵向切片规范

- **PC 前端**：采用与后端同构的纵向切片架构，模块通过 `module.ts` 自注册路由与回收站 `RecycleContributor`，`npm run check:modules` 静态校验跨模块边界（R1~R13）。
- **移动端 uni-app**：共享内核按 L0~L5 单向无环组织，`node scripts/check-modules.mjs` 静态校验 R1~R15（含分包体积与循环依赖）。

---

## ⚙ 配置说明

### 生产配置与安全密钥（config/application-prod.yml）

生产环境的数据库/Redis 口令与国密密钥**不写入仓库，也不写入 jar**，而是放在服务器上 jar 同目录的 `config/application-prod.yml`。Spring Boot 默认会加载 `file:./config/` 下的配置文件，且优先级高于 jar 内同名配置，因此该文件只需写要覆盖的项，其余沿用 jar 内默认值。

**部署步骤**（宝塔 Java 项目 / systemd 通用）：

方式一：执行初始化脚本（自动创建目录、生成满熵随机密钥并设好权限；已存在时拒绝覆盖）

```bash
# 推荐通过环境变量直接传入口令（Redis 无密码可传 WU_REDIS_PASSWORD=''），也可生成后再编辑替换占位符
WU_DB_PASSWORD='你的MySQL密码' WU_REDIS_PASSWORD='你的Redis密码' bash scripts/init-prod-config.sh
```

方式二：手工放置

```bash
mkdir -p /www/server/wuadmin/config
chmod 700 /www/server/wuadmin/config
# 参考 scripts/init-prod-config.sh 中的 YAML 模板填写口令与随机密钥
vi /www/server/wuadmin/config/application-prod.yml
chown -R www:www /www/server/wuadmin/config
chmod 600 /www/server/wuadmin/config/application-prod.yml
```

**三个硬性前提**：

1. **进程工作目录必须是 jar 所在目录**（systemd 配 `WorkingDirectory=/www/server/wuadmin`；宝塔 Java 项目默认满足）。`file:./config/` 是相对进程工作目录，不是 jar 文件路径。
2. **目录权限 700、文件权限 600、属主均为运行用户（`www:www`）**，否则进程进不去目录或读不到配置。
3. **若旧部署仍用 systemd `EnvironmentFile=.../backend.env`，必须移除该行**。Spring 属性优先级为「环境变量 > 外部 config 文件」，残留的环境变量会覆盖 yml，表现为「改了配置不生效」。

**必填项**：

| 配置键 | 说明 |
|--------|------|
| `spring.datasource.password` | MySQL 口令；数据库不在本机时同时配置 `url` / `username` |
| `spring.data.redis.password` | Redis 口令；未设密码时写空字符串 `""` |
| `app.security.crypto.db-storage-key` | 数据库敏感字段 SM4 密钥，长度 ≥ 16 字节（推荐 `openssl rand -hex 32`，超长自动 SM3 归一化为 16 字节） |
| `app.security.crypto.search-index-key` | 加密字段盲索引（`BlindIndexService`）派生密钥，prod 启动强校验 |
| `app.security.crypto.file-storage-key` | 文件落盘加密密钥，长度 ≥ 16 字节（推荐 `openssl rand -hex 32`）；默认开启，缺失即启动失败 |
| `app.security.crypto.sm2.private-key` | 数字信封与日志链锚 SM2 私钥（64 位 Hex），prod 启动强校验；`public-key` 留空即可由私钥自动推导 |

可选：`ai-model-key`（AI 模型 API Key 加密）、`sm2.sign-private-key`（链锚签名与解密私钥分用）。文件落盘加密默认开启（`file-encrypt-enabled: true`），存量明文由魔数嗅探兼容；仅在需要回滚时显式关闭。

> 环境变量方式仍然保留（`WU_DB_PASSWORD`、`WU_REDIS_PASSWORD`、`WU_SECURITY_*` 等），适合容器化或临时覆盖，但优先级高于外置文件；生产环境二选一，不要同时维护两套。

> `scripts/init-prod-config.sh` 本身不含任何真实口令与密钥，仅在首次部署时动态生成全新随机密钥；执行后生成的 `/www/server/wuadmin/config/application-prod.yml` 请务必离线备份，严禁提交到任何仓库。

### 移动端 uni-app 环境变量

| 文件 | 场景 | `VITE_API_BASE_URL` |
|------|------|---------------------|
| `.env` | 本地开发 | `http://127.0.0.1:8080/api` |
| `.env.production` | H5 生产打包 | **`/api`**（同域 Nginx 反代） |
| `.env.production` | 小程序生产 | 另设 `VITE_API_PRODUCTION_ORIGIN=https://app.wushij.com` |

> **切勿**用含局域网 IP 的 `.env` 直接执行 `build:h5` 上传服务器，否则会被编译进产物 JS。

---

## 🔗 源码仓库

| 平台 | 仓库地址 |
|------|----------|
| 🐙 GitHub | <https://github.com/wushij/wu-admin> |
| 🔴 Gitee | <https://gitee.com/wusj17/wu-admin> |

---

## 📜 开源协议

本项目采用 [Apache-2.0 License](LICENSE) 开源协议。

- 允许免费用于个人学习、学术研究以及商业项目二次开发；
- 衍生修改或二次分发请保留原项目的版权声明、许可条款与免责声明；
- 生产环境部署上线前请务必修改默认密码、国密安全密钥（`WU_SECURITY_*`）以及数据库/Redis 等敏感配置。
