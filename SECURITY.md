# 安全策略

## 支持版本

当前维护 1.0.x。安全修复进入最新代码，历史版本不单独回补，请先升级到最新提交再复现。

## 报告漏洞

请勿在公开 Issue 中贴出可直接利用的细节（凭据、完整请求报文、数据导出、绕过步骤）。

- 首选渠道：在 Gitee 项目页通过「私信」联系仓库维护者；
- 如果只能提 Issue，先只描述受影响的模块与影响面，维护者确认后会建立私密沟通。

报告中请包含：

1. 受影响的版本或提交；
2. 受影响的组件、接口或页面；
3. 复现步骤（个人信息与密钥请脱敏）；
4. 实际影响，例如越权读取了哪些数据、能否修改库存或金额；
5. 是否已公开披露。

确认后会尽快评估并给出结论。修复发布前，请给维护者留出处理时间再公开细节。

## 在范围内

- 认证与登录态绕过；
- 越权：门店端、供应商端 Token 调用 `/api/admin/**`，或跨门店、跨供应商访问他人单据；
- SQL 注入、文件上传下载路径穿越、预览/下载签名绕过；
- 密钥或数据库口令泄露；
- 绕过业务入口直接改动库存、金额、成本等受保护数据。

## 不在范围内

- `application-dev.yml` 中的本地默认值（仅开发环境使用）；
- 种子与演示账号的弱口令（仅用于本地与演示环境，部署后应立即修改）；
- 依赖存在 CVE 但当前代码中没有可达的利用路径（仍欢迎告知，但不按漏洞处理）；
- 自行搭建时漏配环境变量、开放端口或使用弱密钥导致的配置问题。

## 安全设计与部署要求

- 生产环境的关键配置全部来自环境变量，缺失即启动失败：`SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD`、`SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT`、`SPRING_DATA_REDIS_PASSWORD`、`FILE_ACCESS_SECRET`、`FILE_SERVER_URL`、`CORS_ALLOWED_ORIGINS`。
- `FILE_ACCESS_SECRET` 用于文件预览/下载地址签名，至少 32 字节，生产必须单独生成。
- 生产环境关闭接口文档（`springdoc` 与 Knife4j 增强）。
- 登录使用 Sa-Token，请求头为 `Authorization: Bearer <token>`，会话存 Redis；`/api/admin`、`/api/store`、`/api/supplier` 按前缀区分账号来源，门店与供应商 Token 不能调用管理端接口。
- 数据边界由门店、供应商与业务单据绑定，系统为单组织多角色，不使用 `tenant_id`。
- 仓库不包含生产密钥；部署时请参考 `supply-chain-backend/.env.example`，不要把真实 `.env` 提交到仓库。
