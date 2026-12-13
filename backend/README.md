# Meiduo Cake Shop API

Java 17 / Spring Boot 3 / Spring Security / Spring JDBC / MySQL 8.

完整的环境配置、角色说明、数据库初始化、图片存储及一体化构建步骤见 [项目 README](../README.md)。

## 启动

从本目录执行 `mvn spring-boot:run`，自动读取本地 `.env`。Flyway 在启动时应用版本化迁移。

`mvn package -Pweb` 会将已有的 `../frontend/dist` 打包进 JAR；执行前先构建前端。

## 接口分组

所有业务接口位于 `/api`，返回 `code`、`message`、`data`。分页结果包含 `items`、`total`、`page`、`size`，页码从0开始。

| 分组 | 用途 |
| --- | --- |
| `/csrf` | 获取写操作需要的 CSRF Token 与请求头名称 |
| `/auth/register`、`/auth/login`、`/auth/logout`、`/auth/password` | 注册、登录、退出、修改密码 |
| `/me` | 当前账号与取货联系资料 |
| `/categories`、`/cakes`、`/cakes/{id}`、`/cakes/{id}/reviews` | 公开商品目录、详情与评价 |
| `/notices`、`/slots?date=YYYY-MM-DD` | 有效公告与预约余量 |
| `/orders/quote`、`/orders` | 服务端报价、创建预约、顾客订单列表 |
| `/orders/{id}/pay`、`/cancel`、`/review`、`/timeline` | 模拟支付、取消退款、评价、订单时间线 |
| `/staff/orders` | 店员订单；子路径 `accept`、`reject`、`ready`、`transfer`、`notes`、`timeline` |
| `/staff/pickup/check`、`/staff/pickup/confirm` | 校验取货码、确认交付 |
| `/staff/directory`、`/staff/handovers` | 制作人转交名单与交班记录 |
| `/admin/categories`、`/admin/cakes` | 商品与分类管理；商品子路径含 `options`、`images`、`images/order`、`cover`、`status` |
| `/admin/slots`、`/admin/slots/copy`、`/admin/booking-days/{date}/status` | 容量、时段复制与整日开关 |
| `/admin/accounts`、`/admin/notices` | 账号与公告管理 |
| `/admin/orders`、`/admin/workspace/orders` | 只读订单查询 |
| `/admin/reports/summary`、`/sales`、`/analytics` | 概览、销售趋势、综合报表 |
| `/admin/logs` | 成功及失败管理操作的审计记录 |

鉴权使用 Session Cookie；写请求先获取 `/api/csrf`，再携带返回的请求头与 Token。浏览器通过同源地址或 Vite 代理访问 API。

## 集成验证

在根目录完成前端构建与 `mvn -f backend/pom.xml package -Pweb` 后，执行 `python scripts/verify_workflows.py`。脚本读取本地配置，创建独立测试库，测试结束后清理测试数据库和 Java 进程。
