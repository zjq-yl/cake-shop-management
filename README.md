# 蛋糕店预约与管理系统

## 在线静态演示

访问 [GitHub Pages 演示版](https://zjq-yl.github.io/campus-activity-springboot/)。页面顶部可以直接选择**顾客、店员或管理员**，体验现有前端的各工作区。演示商品沿用项目中的蛋糕图片，预约、订单及管理操作保存在当前浏览器，刷新后仍可查看；这份演示不会连接 MySQL，也不会处理真实门店订单。浏览器中清除站点数据即可重置演示内容。

在本地构建演示版：

```powershell
cd frontend
npm ci
npm run build:demo
npm run preview
```

推送到 `master` 后，`.github/workflows/pages-demo.yml` 会自动构建并部署。仓库的 **Settings → Pages → Build and deployment** 需要选择 **GitHub Actions**。正式网站仍使用下方的 Java 后端与 MySQL 部署方式。

面向单门店、到店自提场景的 Java Web 应用，包含顾客、店员和管理员三个工作区。前端采用白色背景与莓粉色点缀，商品、预约、订单、账号、公告及操作记录通过后端接口持久化到 MySQL。

<p align="center">
  <img src="docs/images/readme.png" width="960" alt="莓朵蛋糕店网站界面预览">
</p>

> 支付与退款采用**模拟流程**，不会发生实际扣款；当前未接入微信支付、支付宝或短信服务。

## 技术栈

| 层级 | 技术 |
| --- | --- |
| 前端 | Vue 3、Vite 6、Element Plus、ECharts 5 |
| 后端 | Java 17、Spring Boot 3.5、Spring MVC、Spring Security、Spring JDBC |
| 数据库 | MySQL 8、Flyway 版本化迁移 |
| 认证 | 服务端 Session、BCrypt 密码哈希、CSRF 保护 |
| 图片 | 本地文件存储，数据库保存图片地址 |
| 交付 | Vue 静态资源可打包进 Spring Boot JAR，同一端口访问 |

## 功能

| 角色 | 功能 |
| --- | --- |
| 顾客 | 注册登录、分类与搜索、商品详情及相册、尺寸/口味/加料报价、选择取货日期与时段、模拟支付与失败重试、我的订单、取消与退款、取货码、订单时间线、完成后评价、公告、个人资料与修改密码 |
| 店员 | 工作台、接单或拒单、制作看板、制作完成、转交制作、跟进记录、待取货、取货码校验与确认交付、历史订单、交班清单 |
| 管理员 | 经营概览、分类与商品管理、多图上传/封面/排序、6寸与8寸独立启停及定价、口味与加料、预约时段容量与整日开关、批量复制时段、订单追踪、店员账号创建与账号启停、定时置顶公告、销售统计/明细/CSV、成功及失败操作日志 |

管理员负责管理和查询，订单接单、制作、核销由店员账号执行。顾客只能访问自己的订单。

### 订单流程

```mermaid
stateDiagram-v2
    [*] --> 待支付: 提交预约并占用名额
    待支付 --> 待接单: 模拟支付成功
    待支付 --> 已取消: 主动取消或支付超时
    待接单 --> 已取消: 顾客取消或店员拒单并退款
    待接单 --> 制作中: 店员接单
    制作中 --> 待取货: 制作人完成制作
    待取货 --> 已交付: 核对取货码并确认交付
    已交付 --> [*]: 可提交一次评价
```

- 报价由服务器计算；商品规格或价格变化后，需要重新确认报价。
- 待支付订单有效期为15分钟，后台每30秒检查超时订单并释放名额。
- 重复提交、重复支付和重复退款通过请求编号、事务及唯一约束防重。
- 已接单订单不能由顾客自助取消；只有当前制作人可以完成制作或转交给其他有效店员。
- 订单保存商品、图片地址、规格和价格快照，后续改价不影响历史订单。
- 销售额按**完成取货时间**统计，新建订单按**下单时间**统计，退款按**退款发生时间**统计。

## 快速启动

### 1. 准备环境

安装 Java 17、Maven 3.9、Node.js（支持 Vite 6 的版本）和 MySQL 8，并确保 `java`、`mvn`、`node`、`npm` 可在终端执行。

创建数据库（已有数据库请直接使用，不要删除重建）：

```sql
CREATE DATABASE IF NOT EXISTS meiduo_cake_shop
  CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
```

### 2. 配置本地环境

首次配置时复制示例文件；已有 `backend/.env` 时保留原配置：

```powershell
cp backend/.env.example backend/.env
```

编辑 `backend/.env` 中的数据库连接、管理员初始账号和取货码密钥。真实密码不应写入源码或提交到 Git。

| 配置项 | 用途 |
| --- | --- |
| `DB_URL` | MySQL JDBC 连接地址，默认库名 `meiduo_cake_shop` |
| `DB_USERNAME` / `DB_PASSWORD` | MySQL 账号与密码 |
| `SERVER_PORT` | 服务端口，默认 `8080` |
| `UPLOAD_DIRECTORY` | 上传文件目录，默认 `./uploads`，相对后端启动目录 |
| `PICKUP_CODE_KEY` | 固定的 Base64 格式32字节密钥，用于加密取货码 |
| `INITIAL_ADMIN_PHONE` / `INITIAL_ADMIN_PASSWORD` | 首次初始化管理员；已有账号不会被覆盖 |


首次启动会自动执行 `backend/src/main/resources/db/migration` 下的 Flyway 迁移，创建业务表并导入现有18款蛋糕。管理员登录后可维护今后的预约日期和时段。顾客通过网站注册；店员由管理员创建，初始密码在创建成功时显示一次。

### 3. 开发模式

在两个终端分别启动后端和前端：

```powershell
# 终端一，从项目根目录执行
cd backend
mvn spring-boot:run
```

```powershell
# 终端二，从项目根目录执行
cd frontend
npm.cmd ci
npm.cmd run dev
```

前端通常为 `http://localhost:5173`，以终端实际输出为准。Vite 将 `/api` 和 `/uploads` 代理到 `http://localhost:8080`。使用其他后端地址时，可设置 `VITE_API_TARGET`。

### 4. 一体化运行

从项目根目录构建并启动：

```powershell
./scripts/build.ps1
./scripts/start.ps1
```

如果 Maven 未加入 PATH，可以指定路径：

```powershell
./scripts/build.ps1 -MavenCommand 'D:\apache-maven-3.9.9\bin\mvn.cmd'
```

构建脚本默认复用已安装的前端依赖。修改依赖或需要重新安装时，加上 `-InstallDependencies`；Windows 下重新安装前应先停止 Vite 开发服务，避免文件占用。

构建后的 JAR 为 `backend/target/cake-shop-backend-1.0.0-SNAPSHOT.jar`。启动后访问 **http://localhost:8080**，无需单独运行 Vite。也可从 `backend` 目录执行：

```powershell
java -jar target/cake-shop-backend-1.0.0-SNAPSHOT.jar
```

从 `backend` 目录启动，才能自动读取该目录下的 `.env` 并使用预期的上传目录。

## 数据与图片保存位置

- **业务数据**：保存在 MySQL 的 `meiduo_cake_shop` 中，页面不再使用 localStorage 模拟业务数据。
- **原有商品照片与装饰素材**：位于 `frontend/public/images/`，打包后随网站分发。
- **管理员上传的照片**：默认写入 `backend/uploads/`，以随机文件名保存，浏览器通过 `/uploads/文件名` 访问；数据库的 `cake_image` 表保存地址与顺序。
- **历史订单图片**：移除商品相册记录时保留磁盘文件，避免破坏历史订单快照或其他商品引用。
- **README 预览图**：位于 `docs/images/readme.png`，不会因重新构建前端而被清理。

上传支持 JPG、PNG、WebP，单张不超过10 MB，每个商品最多10张。页面按比例完整显示图片。

迁移或备份项目时，需要一起保留 **MySQL 数据、上传目录及 `PICKUP_CODE_KEY`**。Git 不包含数据库内容、运行时上传文件或真实 `.env`。

## 项目结构

```text
cake-shop-management/
├─ frontend/
│  ├─ public/images/           # 原有商品及装饰图片
│  └─ src/                     # 三个角色的页面、接口调用和样式
├─ backend/
│  ├─ src/main/java/           # 认证、商品、预约、订单、管理接口
│  ├─ src/main/resources/
│  │  └─ db/migration/         # Flyway 数据库迁移
│  ├─ .env.example            # 不含真实凭据的配置模板
│  └─ uploads/                # 运行时上传目录，Git 忽略
├─ scripts/                   # 构建、启动及业务集成验证
└─ docs/images/               # 项目说明图片
```

## 验证

常规构建检查：

```powershell
npm.cmd run build --prefix frontend
mvn -f backend/pom.xml package -Pweb
```

业务集成验证使用**单独生成的临时 MySQL 数据库**，启动独立 Java 进程，结束后删除测试库，不修改正式业务库。测试使用的 MySQL 账号需要建库和删库权限：

```powershell
python -m pip install -r scripts/requirements.txt
python scripts/verify_workflows.py
```

验证覆盖三角色权限、预约报价、支付成功/失败、防重、超时、退款、制作转交、取货核销、评价、最后名额并发、图片上传、公告时效、时段复制、报表、操作日志及服务重启后持久化。

## 开发约定

- 每个完整功能使用英文 Conventional Commits，例如 `feat(orders): add pickup verification`。
- 新增数据库变更应增加新的 Flyway 迁移，不修改已经执行过的迁移文件。
- `.idea`、`.awb`、依赖目录、构建产物、上传目录、日志和真实凭据均由 `.gitignore` 排除。
- 本地提交与远程推送分开进行；`git commit` 不会自动推送到远程仓库。
