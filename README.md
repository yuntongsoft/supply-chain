<p align="center">
  <h1 align="center">供应链协同采购平台</h1>
  <p align="center">
    <strong>Supply Chain Collaborative Procurement Platform</strong>
  </p>
  <p align="center">
    <a href="#-交流反馈">联系</a> •
    <a href="#-在线体验">体验</a> •
    <a href="#-功能特性">功能</a> •
    <a href="#-技术栈">技术栈</a> •
    <a href="#-项目结构">结构</a> •
    <a href="#-快速开始">部署</a> •
    <a href="#-项目预览">预览</a>
  </p>
</p>

---

基于 Java 17 + Spring Boot 3 + Vue 3 构建的企业级供应链协同采购管理系统，包含后端服务、管理后台和微信小程序端。核心功能覆盖采购订单全生命周期：需求汇总 → 询价比价 → 供应商报价 → 采购下单 → 履约跟踪 → 异常预警，适用于零售、餐饮、制造等企业级采购协同场景。

> **⚠️ 项目状态**：核心功能已实现并跑通，部分功能持续迭代优化中。欢迎 Star ⭐ 关注更新，也期待你的反馈和贡献。

---

## 📮 交流反馈

如需技术交流或试用咨询，请添加微信 `mtools123`（备注：供应链项目）

![微信二维码](docs/screenshots/wechat-qr.png)

---

## 🌐 在线体验

### 管理后台（PC端）

🔗 访问地址：[https://scm.yuntongsoft.cn](https://scm.yuntongsoft.cn)

| 角色 | 账号 | 密码 |
|------|------|------|
| 管理员 | admin | admin123 |

### 供应商 & 门店入口（移动端）

🔗 访问地址：[https://app.yuntongsoft.cn](https://app.yuntongsoft.cn) ｜ 扫码直达 ↓

![APP应用](docs/screenshots/app-qrcode.png)

| 角色 | 账号 | 密码 |
|------|------|------|
| 门店 | DEMO_RT01| 123456|
| 供应商 | 13905341001| 123456|

> 💡 **提示**：演示数据会定期重置，请放心操作。微信内如无法直接打开链接，请点击右上角「⋯」→「在浏览器中打开」。

---

## ✨ 功能特性

### 总部管理后台
- **数据看板** — 采购统计卡片、待处理事项、金额趋势与品类分布
- **要货审核** — 单条/批量审核与驳回，驳回需填写原因并保留审核日志；支持按商品智能汇总多门店需求、导入 Excel 要货数据
- **询价管理** — 基于需求汇总自动发起、手工新建或直接询价，可调整参与供应商并跟踪报价进度
- **报价对比** — 按价格、可供数量、供货周期、质保、配送方式、售后承诺等维度对比，支持分店分配、采购价维护与历史报价查询
- **采购下单** — 选中报价后生成采购单，支持预编辑和异常标记
- **履约跟踪** — 跟踪配货、发货、门店收货到完结的全过程，查看各门店收货进度
- **异常管理** — 覆盖逾期未配货/未发货、数量差异、质量问题等场景，支持总部标记处理与供应商在线响应
- **数据报表** — 门店多维分析、采购品类分析、供应商绩效分析（中标率、履约表现），支持导出
- **基础档案** — 商品与分类、供应商绑定、门店档案、门店与供应商账号管理
- **供应商管理** — 入驻审核、绑定商品、报价与订单记录、中标率与履约评分
- **系统管理** — 用户、角色、菜单、数据字典、系统参数、操作日志、消息配置与文件管理

### 门店端（小程序）
- **新建要货单** — 按商品分类选品，填写数量、期望到货时间和紧急程度
- **要货进度** — 要货单列表与详情、状态筛选、撤回待审核单据、查看驳回原因与采购进度
- **收货确认** — 待收货与历史记录、按实收数量确认、支持部分收货
- **收货异常上报** — 数量差异、质量问题时提交异常并上传图片/视频材料
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

### 供应商端（小程序）
- **询价中心** — 待报价、已报价、已中标、未中标统计与询价列表
- **报价填报** — 填写单价、可供数量、供货周期、质保、配送方式与售后说明，支持材料上传和撤回报价
- **履约管理** — 待配货/待发货任务、配货登记、按直配或集采集配模式登记发货与物流信息
- **异常响应** — 查看门店或总部提交的异常并在线反馈处理结果
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

---

## 🛠 技术栈

### 后端
| 技术 | 版本 | 说明 |
|------|------|------|
| Java | 17 | LTS 版本 |
| Spring Boot | 3.2.x | 企业级框架 |
| MyBatis Plus | 3.5.x | 增强 ORM |
| Sa-Token | 1.37.x | 权限认证 |
| Knife4j | 4.5.x | API 文档 |
| MySQL | 8.0+ | 关系型数据库 |
| Redis | 7.x | 缓存 & 会话 |
| Hutool | 5.8.x | 工具类库 |
| Apache POI | 5.2.x | Excel 导入导出 |
| X-File-Storage | 2.0.x | 文件存储 |

### 管理后台前端
| 技术 | 版本 | 说明 |
|------|------|------|
| Vue | 3.4.x | 组合式 API |
| TypeScript | 5.4.x | 类型安全 |
| Element Plus | 2.6.x | UI 组件库 |
| Vite | 5.2.x | 构建工具 |
| Pinia | 2.1.x | 状态管理 |
| Vue Router | 4.3.x | 路由管理 |
| ECharts | 5.5.x | 数据可视化 |

### 移动端（微信小程序）
| 技术 | 说明 |
|------|------|
| UniApp | 跨平台开发框架 |
| 微信小程序 | 目标平台 |

---

## 📁 项目结构

```
supply-chain/
├── supply-chain-backend/                # 后端服务（Spring Boot）
│   ├── src/main/java/com/supplychain/
│   │   ├── common/                      # 公共能力：注解、切面、配置、常量、枚举、异常、工具
│   │   └── module/                      # 业务模块
│   │       ├── dashboard/               # 数据看板
│   │       ├── dict/                    # 数据字典
│   │       ├── file/                    # 文件管理
│   │       ├── inquiry/                 # 询价与报价
│   │       ├── product/                 # 商品管理
│   │       ├── purchase/                # 采购下单、履约跟踪、异常处理
│   │       ├── report/                  # 报表统计
│   │       ├── store/                   # 门店要货与收货
│   │       ├── supplier/                # 供应商管理
│   │       └── system/                  # 用户、角色、菜单、通知、日志
│   ├── src/main/resources/              # 配置文件
│   ├── sql/                             # 数据库脚本（初始化 + 升级迁移）
│   ├── Dockerfile                       # 后端镜像构建
│   ├── docker-compose.yml               # 容器编排
│   └── pom.xml
├── supply-chain-admin/                  # 管理后台（Vue 3）
│   ├── src/
│   │   ├── api/                         # 接口请求
│   │   ├── components/                  # 公共组件
│   │   ├── directives/                  # 权限指令
│   │   ├── layout/                      # 布局组件
│   │   ├── router/                      # 路由配置
│   │   ├── store/                       # 状态管理
│   │   ├── styles/                      # 全局样式
│   │   ├── types/                       # TypeScript 类型
│   │   ├── utils/                       # 工具函数
│   │   └── views/                       # 页面视图（看板、要货、询价、采购、供应商、系统管理等）
│   ├── package.json
│   └── vite.config.ts
├── supply-chain-app/                    # 微信小程序（UniApp）
│   ├── components/                      # 公共组件（自定义 TabBar、空状态）
│   ├── pages/
│   │   ├── login/                       # 登录、协议签署
│   │   ├── store/                       # 门店端
│   │   │   ├── index/                   # 首页
│   │   │   ├── inquiry/                 # 要货单：新建、列表、详情、采购进度、消息
│   │   │   ├── receipt/                 # 收货确认
│   │   │   └── mine/                    # 个人中心、异常上报、设置
│   │   └── supplier/                    # 供应商端
│   │       ├── inquiry/                 # 询价中心
│   │       ├── quote/                   # 报价填报
│   │       ├── fulfillment/             # 履约管理（配货、发货、异常）
│   │       ├── shipping/                # 发货登记
│   │       ├── notification/            # 消息通知
│   │       └── profile/                 # 个人中心、设置
│   ├── utils/                           # 请求封装、登录态、字典、状态映射等
│   ├── manifest.json
│   └── pages.json
├── docs/                                # 文档 & 截图
└── pom.xml                              # Maven 父工程
```

---

## 🚀 快速开始

### 环境要求

- JDK 17+
- Node.js 18+
- MySQL 8.0+
- Redis 7.0+
- Maven 3.8+
- pnpm（推荐）或 npm

### 方式一：Docker Compose（推荐）

```bash
# 克隆项目
git clone https://gitee.com/jianxun123/supply-chain.git
cd supply-chain/supply-chain-backend

# 配置环境变量
cp .env.example .env
# 编辑 .env 填入数据库密码等配置

# 一键启动（MySQL + Redis + 后端）
docker-compose up -d
```

### 方式二：本地开发

**1. 初始化数据库**

```bash
# 创建数据库并导入
mysql -u root -p < supply-chain-backend/sql/supply_chain.sql
```

**2. 启动后端**

```bash
cd supply-chain-backend

# 修改 src/main/resources/application.yml 中的数据库和 Redis 连接信息

# 编译运行
mvn clean package -DskipTests
java -jar target/supply-chain-backend.jar
```

后端启动后访问 API 文档：`http://localhost:8080/doc.html`

**3. 启动管理后台前端**

```bash
cd supply-chain-admin

# 安装依赖
pnpm install

# 修改 .env.development 中的 API 地址

# 启动开发服务器
pnpm dev
```

前端访问地址：`http://localhost:3000`

**4. 启动微信小程序**

使用 HBuilderX 打开 `supply-chain-app` 目录，运行到微信小程序模拟器即可。

---

## 📷 项目预览

### 管理后台

| 管理登录 | 要货审核 |
|:---:|:---:|
| ![管理登录](docs/screenshots/管理登录.png) | ![要货审核](docs/screenshots/要货审核.png) |

| 询价管理 | 询价对比 |
|:---:|:---:|
| ![询价管理](docs/screenshots/询价管理.png) | ![询价对比](docs/screenshots/询价对比.png) |

| 采购履约 | 异常处理 |
|:---:|:---:|
| ![采购履约](docs/screenshots/采购履约.png) | ![异常处理](docs/screenshots/异常处理.png) |

| 商品管理 | |
|:---:|:---:|
| ![商品管理](docs/screenshots/商品管理.png) | |

### 微信小程序/H5（供应商/门店端）

| 登录 | 供应商询价 |
|:---:|:---:|
| ![登录](docs/screenshots/登录.png) | ![供应商询价](docs/screenshots/供应商询价.png) |

| 供应商履约 | 供应商异常处理 |
|:---:|:---:|
| ![供应商履约](docs/screenshots/供应商履约.png) | ![供应商异常处理](docs/screenshots/供应商异常处理.png) |

| 门店要货 | 要货采购进度 |
|:---:|:---:|
| ![门店要货](docs/screenshots/门店要货.png) | ![要货采购进度](docs/screenshots/要货采购进度.png) |

| 门店收货 | |
|:---:|:---:|
| ![消息通知](docs/screenshots/门店收货.png) | |

---

## 📄 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
