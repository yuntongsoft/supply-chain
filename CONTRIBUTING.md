# 贡献指南

感谢参与。动手之前请先读 [AGENTS.md](AGENTS.md)，环境依赖、包结构、业务不变量和数据库迁移规则都在那里，本文件只说明协作流程。

## 环境要求

- JDK 17、Maven 3.8+
- MySQL 8.0.13+（迁移脚本使用函数索引）、Redis 6.0+
- Node.js 18+、pnpm（管理后台以 `pnpm-lock.yaml` 为准）
- HBuilderX（运行微信小程序）

本地启动步骤见 [AGENTS.md](AGENTS.md) 的「本地启动」，数据库脚本按文件名顺序执行，不要跳期次。

## 分支与提交

- 从 `master` 切分支，命名用 `feat/`、`fix/`、`docs/`、`refactor/` 前缀加简短描述；
- 外部贡献通过 Pull Request 合并，不要直接推送 `master`；
- 一个 PR 只做一件事，无关重构和格式调整分开提交；
- 改动前先开 Issue 对齐方案，尤其是涉及表结构、状态流转、权限的改动。

提交信息用一句话说明「为什么改」，语言与仓库历史保持一致；涉及迁移脚本时在正文写清执行顺序。

## 提交前必须通过

```bash
# 后端单元测试
cd supply-chain-backend
mvn test

# 管理后台类型检查与构建
cd supply-chain-admin
pnpm typecheck
pnpm build
```

GitHub 镜像仓在 push 与 PR 时运行 GitHub Actions：后端 `mvn clean package`（含单元测试），管理后台 `pnpm typecheck` 与 `pnpm build`。CI 只覆盖编译、单测与构建，本地仍要跑通上面的命令，并把受影响链路的验证方式写进 PR 描述。小程序改动在 HBuilderX 的微信小程序模拟器中走通页面。

单元测试和构建只是门禁，不等于功能可用。涉及库存、审核、作废、跨端展示的改动，需要把受影响的端到端流程实际跑一遍，并在 PR 中说明验证方式。

## 代码约定

- 请求入参用 `vo/XxxVO`，响应出参用 `dto/XxxDTO`，不要把 entity 直接返回给前端；
- 统一返回 `Result<T>`，分页返回 `Result<PageResult<T>>`，分页入参用 `PageParam`；
- 业务失败抛 `BusinessException`，不要在 Controller 里自己拼错误响应；
- 管理端写接口必须声明 `@SaCheckPermission`，需要审计的写操作加 `@OperationLog`；
- 所有库存变动必须走 `InventoryMovementSupport`，禁止直接更新 `wms_inventory`；
- 往来台账 `ledger_entry` 只允许经 `LedgerSupport` 写入：Mapper 不出 finance 模块、行只增不改不删，作废写指回原行的反向行；
- 金额、单价、数量统一用 `BigDecimal`，精度按 AGENTS.md 的字段约定；
- 构造器注入统一用 Lombok `@RequiredArgsConstructor`；
- 遵循根目录 `.editorconfig`：UTF-8、LF，Java/XML 4 空格，前端、YAML、SQL 2 空格；
- 注释只解释不明显的「为什么」，用中文，不复述代码。

## 数据库迁移

- 新增结构或种子数据时新建 `YYYY-MM-DD-主题.sql`，不要修改已执行过的脚本；
- 脚本必须可重复执行：建表用 `CREATE TABLE IF NOT EXISTS`，加列前查 `information_schema`，种子用唯一键或 `WHERE NOT EXISTS` 去重；
- 菜单按 `menu_code` 定位，禁止写死 `sys_menu` 主键；
- 脚本头部写依赖自检，缺前置数据时明确提示先执行哪个脚本；
- 后端代码与迁移脚本放在同一个 PR，并在描述中写明执行顺序。

## 前端

- 管理端接口统一写在 `src/api/index.ts`，按钮权限用 `v-permission`；一次点击会连续调用多个接口的按钮用 `v-permission.all`；
- 新增页面除了 Vue 文件，还要在迁移脚本中插入菜单记录，否则路由不会注册；
- 门店端不得展示成本、进价与毛利，销售相关接口也不应下发这些字段；
- 小程序门店端页面在 `pages/store/**`，供应商端在 `pages/supplier/**`，两端不要互相引用；
- 状态文案与字典读取走 `utils/status.js`、`utils/dict.js`，不要在页面里硬编码。

## 不要做

- 不要引入 `tenant_id` 或多租户改造；
- 不要绕过 `InventoryMovementSupport` 直接改库存表，也不要绕过 `LedgerSupport` 写 `ledger_entry`；
- 不要向门店端返回或展示成本、进价、毛利；
- 不要提交密钥、真实手机号、邮箱、明文密码或未脱敏的种子数据；
- 不要修改历史迁移脚本，不要写死菜单主键；
- 不要引入 Actuator、指标、APM、traceId、告警等运维监控组件；
- 不要引入 Spring AI、向量库、工作流引擎、Agent 编排框架；AI 接入只用 JDK 自带 `HttpClient` + Jackson，逐条约束见 [AGENTS.md](AGENTS.md) 的「AI 接入」一节；
- 不要让 AI 直接写库或绕过 `InventoryMovementSupport` 改库存；不要把模型密钥、个人信息、价格与成本直发外部模型；
- 不要在门店端或供应商端开放模型配置或开关；
- 不要把 AI 生成的自由文本理由下发到门店端或供应商端，两端只出结构化数量与固定模板文案；也不要在审核或提交事务内同步调用模型；
- 不要提交 `target/`、`dist/`、`node_modules/` 等构建产物和本地配置。

## 安全问题

请按 [SECURITY.md](SECURITY.md) 私下报告，不要在公开 Issue 中贴出可直接利用的细节。
