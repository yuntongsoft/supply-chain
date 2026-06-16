# 供应链协同采购平台 - 后端服务

## 项目简介

供应链协同采购平台是一个面向零售连锁企业的 B2B 采购管理系统，实现门店要货、总部审核、供应商询价、采购履约的全链路数字化管理。

### 核心功能

- **门店端**：要货申请、收货确认、库存管理
- **管理后台**：要货审核、需求汇总、询价管理、采购订单、供应商管理
- **供应商端**：报价管理、订单履约、发货管理
- **系统管理**：用户管理、角色权限、数据字典、系统配置

## 技术栈

### 核心技术

| 技术 | 版本 | 说明 |
|------|------|------|
| Java | 17 | 编程语言 |
| Spring Boot | 3.2.2 | 应用框架 |
| MyBatis-Plus | 3.5.5 | ORM 框架 |
| MySQL | 8.0+ | 关系型数据库 |
| Sa-Token | 1.37.0 | 认证授权框架 |
| Knife4j | 4.5.0 | API 文档工具 |

### 辅助工具

- **Lombok**：简化实体类代码
- **Hutool**：Java 工具类库
- **Maven**：项目构建和依赖管理

## 项目结构

```
supply-chain-backend/
├── src/main/java/com/supplychain/
│   ├── common/                 # 通用组件
│   │   ├── BaseEntity.java     # 基础实体类（包含 id、createTime、updateTime、deleted）
│   │   ├── GlobalExceptionHandler.java  # 全局异常处理器
│   │   ├── PageParam.java      # 分页请求参数
│   │   ├── PageResult.java     # 分页响应结果
│   │   └── Result.java         # 统一响应结果封装
│   ├── config/                 # 配置类
│   │   ├── CorsConfig.java     # 跨域配置（CORS）
│   │   ├── Knife4jConfig.java  # API 文档配置
│   │   ├── MyBatisPlusConfig.java  # MyBatis-Plus 分页插件配置
│   │   └── SaTokenConfig.java  # Sa-Token 认证拦截器配置
│   ├── controller/             # 控制器层（REST API）
│   │   ├── AuthController.java           # 认证管理（登录、登出）
│   │   ├── DashboardController.java      # 首页看板
│   │   ├── PurchaseRequestController.java    # 要货单管理
│   │   ├── InquiryController.java        # 询价单管理
│   │   ├── PurchaseOrderController.java  # 采购订单管理
│   │   ├── SupplierController.java       # 供应商管理
│   │   ├── StoreController.java          # 门店管理
│   │   ├── ProductController.java        # 商品管理
│   │   ├── MaterialController.java       # 物料管理
│   │   ├── SysUserController.java        # 系统用户管理
│   │   ├── SysRoleController.java        # 角色管理
│   │   ├── DictController.java           # 数据字典
│   │   └── ...                           # 其他业务控制器
│   ├── entity/                 # 实体类（对应数据库表）
│   │   ├── PurchaseRequest.java        # 要货单
│   │   ├── PurchaseOrder.java          # 采购订单
│   │   ├── InquiryOrder.java           # 询价单
│   │   ├── Quote.java                  # 报价单
│   │   ├── Supplier.java               # 供应商
│   │   ├── Store.java                  # 门店
│   │   ├── Product.java                # 商品
│   │   ├── SysUser.java                # 系统用户
│   │   └── ...                         # 其他实体类
│   ├── mapper/                 # 数据访问层（MyBatis Mapper）
│   │   ├── PurchaseRequestMapper.java
│   │   ├── PurchaseOrderMapper.java
│   │   └── ...
│   ├── service/                # 业务逻辑层
│   │   ├── impl/               # Service 实现类
│   │   │   ├── PurchaseRequestServiceImpl.java
│   │   │   └── ...
│   │   ├── PurchaseRequestService.java
│   │   └── ...
│   ├── util/                   # 工具类
│   │   └── LoginUserUtil.java  # 当前登录用户工具类
│   └── SupplyChainApplication.java  # Spring Boot 主启动类
├── src/main/resources/
│   ├── application.yml         # 主配置文件
│   ├── application-dev.yml     # 开发环境配置
│   └── mapper/                 # MyBatis XML 映射文件
├── sql/
│   └── init.sql                # 数据库初始化脚本
└── pom.xml                     # Maven 配置文件
```

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.6+
- MySQL 8.0+

### 安装步骤

#### 1. 克隆项目

```bash
git clone <repository-url>
cd supply-chain.sql-backend
```

#### 2. 初始化数据库

```bash
# 创建数据库
mysql -u root -p -e "CREATE DATABASE supply_chain CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"

# 导入初始化脚本
mysql -u root -p supply_chain < sql/init.sql
```

#### 3. 修改配置文件

编辑 `src/main/resources/application.yml`，修改数据库连接信息：

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/supply_chain?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Shanghai
    username: root
    password: your_password
```

#### 4. 编译项目

```bash
mvn clean install
```

#### 5. 启动应用

```bash
mvn spring-boot:run
```

或者直接运行主类：`com.supplychain.SupplyChainApplication`

#### 6. 访问应用

- **API 文档**：http://localhost:8080/doc.html
- **后端接口**：http://localhost:8080/api/...

### 默认账号

系统初始化后，默认管理员账号：

- 用户名：`admin`
- 密码：`123456`

## 核心业务流程

### 1. 要货流程

```
门店提交要货申请 
  → 总部审核（通过/驳回）
  → 智能需求汇总（按商品聚合）
  → 生成询价单
  → 供应商报价
  → 确定供应商并生成采购订单
  → 供应商配货发货
  → 门店收货确认
```

### 2. 询价流程

```
需求汇总生成询价单 
  → 推送给多个供应商
  → 供应商在线报价
  → 比价选择最优报价
  → 生成采购订单
```

### 3. 采购履约流程

```
采购订单生成 
  → 供应商配货
  → 供应商发货
  → 物流运输
  → 门店收货
  → 异常处理（如有）
```

## API 文档

项目集成了 Knife4j，启动后可访问：

**地址**：http://localhost:8080/doc.html

文档包含所有接口的详细说明、请求参数、响应示例，支持在线调试。

## 配置说明

### 主要配置文件

- `application.yml`：主配置文件（服务器端口、数据源、MyBatis-Plus、Sa-Token、Knife4j 等）
- `application-dev.yml`：开发环境特定配置

### 关键配置项

#### 服务器配置

```yaml
server:
  port: 8080  # 服务端口
```

#### 数据源配置

```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/supply_chain
    username: root
    password: root
    hikari:
      maximum-pool-size: 20  # 最大连接池大小
```

#### Sa-Token 配置

```yaml
sa-token:
  token-name: Authorization  # Token 名称
  timeout: 86400  # Token 有效期（24小时）
  is-concurrent: true  # 允许并发登录
```

## 开发规范

### 代码规范

1. **命名规范**
   - 类名：大驼峰（PascalCase），如 `PurchaseRequestService`
   - 方法名：小驼峰（camelCase），如 `getById`
   - 常量：全大写+下划线，如 `MAX_PAGE_SIZE`

2. **注释规范**
   - 所有类必须包含类注释（作者、版本、功能说明）
   - 所有公共方法必须包含方法注释（参数、返回值、异常）
   - 复杂逻辑必须添加行内注释

3. **异常处理**
   - 使用全局异常处理器统一处理异常
   - 业务异常抛出 `RuntimeException`
   - 参数校验异常抛出 `IllegalArgumentException`

### RESTful API 设计规范

- GET：查询资源
- POST：创建资源
- PUT：更新资源
- DELETE：删除资源
- 路径使用名词复数，如 `/api/purchase-requests`

### 数据库规范

- 表名：小写+下划线，如 `purchase_request`
- 字段名：小写+下划线，如 `create_time`
- 每张表必须包含：`id`、`create_time`、`update_time`、`deleted`
- 使用逻辑删除（`deleted` 字段：0-未删除，1-已删除）

## 常见问题

### 1. 启动时提示数据库连接失败

**原因**：数据库未启动或配置错误  
**解决**：
- 检查 MySQL 服务是否运行
- 确认 `application.yml` 中的数据库地址、用户名、密码正确
- 确认数据库 `supply_chain` 已创建并导入初始化脚本

### 2. 接口返回 401 Unauthorized

**原因**：未登录或 Token 过期  
**解决**：
- 先调用 `/api/admin/auth/login` 接口获取 Token
- 在请求头中添加：`Authorization: Bearer <token>`

### 3. 分页查询不生效

**原因**：MyBatis-Plus 分页插件未配置  
**解决**：
- 确认 `MyBatisPlusConfig` 配置类存在且被扫描
- 确认使用了 `Page<T>` 对象进行分页查询

## 项目优化建议

### 已完成优化

✅ 完善所有配置文件的详细注释  
✅ 为所有公共类和方法添加完整的 JavaDoc 注释  
✅ 修复 lambda 表达式引用变量的编译错误  
✅ 优化 BaseEntity 添加 deleted 字段注释  

### 后续优化方向

1. **性能优化**
   - 添加 Redis 缓存热点数据
   - 优化慢查询 SQL，添加索引
   - 使用异步处理耗时操作

2. **安全增强**
   - 添加接口限流机制
   - 敏感数据加密存储
   - SQL 注入防护加固

3. **可维护性**
   - 抽取通用业务逻辑到基类
   - 添加单元测试覆盖核心业务
   - 集成 CI/CD 自动化部署

4. **监控与日志**
   - 集成 Prometheus + Grafana 监控
   - 添加链路追踪（SkyWalking）
   - 日志分级存储和归档

## 联系方式

- **技术支持**：support@supplychain.com
- **问题反馈**：请在 Issues 中提交

## 许可证

本项目仅供学习和内部使用，未经授权不得用于商业用途。

---

**最后更新时间**：2026-05-30
