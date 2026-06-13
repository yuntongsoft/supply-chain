# supply-chain

#### 介绍
基于 Java 21 + Spring Boot 3 + Vue 3 构建的企业级供应链协同采购管理系统，包含后端服务、管理后台和微信小程序端。核心功能涵盖采购订单全流程管理（询价、报价、下单、履约、收货）、多门店协同、供应商管理、异常处理与履约监控，适用于企业级采购协同场景。

> **⚠️ 项目状态**: 本项目目前处于**开发完善阶段**，核心功能已实现，部分功能仍在迭代优化中，敬请期待

#### 软件架构

### 后端技术栈
| 分类 | 技术 | 版本 | 说明 |
|------|------|------|------|
| 语言 | Java | 21 | LTS 版本，支持虚拟线程 |
| 框架 | Spring Boot | 3.2.x | 社区成熟，生态完善 |
| ORM | MyBatis Plus | 3.5.x | 增强版MyBatis，简化CRUD |
| 数据库 | MySQL | 8.0+ | 稳定可靠，支持JSON字段 |
| 认证 | JWT | - | 无状态Token认证 |
| 文档 | SpringDoc OpenAPI | 2.3.x | API自动文档生成 |

### 前端技术栈
| 分类 | 技术 | 版本 | 说明 |
|------|------|------|------|
| 框架 | Vue | 3.4.x | 组合式API，性能优秀 |
| UI组件 | Element Plus | 2.6.x | 企业级组件库 |
| 语言 | TypeScript | 5.4.x | 类型安全 |
| 构建工具 | Vite | 6.5.x | 快速构建 |
| 路由 | Vue Router | 4.3.x | 单页应用路由 |
| 状态管理 | Pinia | 2.1.x | Vue官方状态管理 |

### 移动端技术栈
| 分类 | 技术 | 说明 |
|------|------|------|
| 框架 | UniApp | 跨平台开发框架 |
| 目标平台 | 微信小程序 | 主流小程序平台 |

## 📷 项目预览
### 管理后台
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092603_531.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092625_066.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092640_257.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092719_328.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092744_443.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092807_210.png)
![输入图片说明](docs/screenshotsScreenShot_2026-06-13_092819_906.png)
### 移动端小程序
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093605_62_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093606_63_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093608_65_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093610_67_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093609_66_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093612_69_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093613_70_37.jpg)
![输入图片说明](docs/screenshots%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613093639_73_37.jpg)

如需技术交流，请添加微信 `mtools123`（备注：供应链项目）

![输入图片说明](%E5%BE%AE%E4%BF%A1%E5%9B%BE%E7%89%87_20260613114618_74_37.jpg)
