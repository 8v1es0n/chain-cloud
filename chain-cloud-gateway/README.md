# chain-cloud-gateway（智链云途统一网关服务）

> 基于 Spring Cloud Gateway 构建的统一流量入口，负责微服务动态路由转发、统一 Token 校验、端侧角色鉴权以及下游用户信息透传。

---

## 一、模块职责

- **统一入口与路由转发**：监听端口 `9527`，基于 Nacos 服务发现（`lb://`）将各端请求路由至对应聚合微服务，并自动剥离端前缀（`StripPrefix=1`）。
- **来源标识注入**：为转发至下游的请求统一添加 `X-Request-From: chain-cloud-gateway` 请求头，配合下游 `UserInterceptor` 防止绕过网关直接访问微服务。
- **统一 Token 校验与角色鉴权**：基于 `TokenGatewayFilter` + 端侧 `GatewayFilterFactory`（`ManagerToken`、`CourierToken`、`DriverToken`、`CustomerToken`）实现白名单放行、公钥验签、角色校验与上下文透传。
- **跨域处理**：通过 `CorsConfig` 及默认过滤器 `DedupeResponseHeader` 统一处理跨域响应头。

---

## 二、路由转发规则

配置位置：`src/main/resources/bootstrap-local.yml`

| 路由 ID | 匹配路径 | 目标微服务 | Token 过滤器 | 说明 |
|---|---|---|---|---|
| `chain-cloud-ms-web-manager` | `/manager/**` | `lb://chain-cloud-ms-web-manager` | `ManagerToken`（已启用） | 管理后台聚合服务 |
| `chain-cloud-ms-web-courier` | `/courier/**` | `lb://chain-cloud-ms-web-courier` | `CourierToken`（已启用） | 快递员端聚合服务 |
| `chain-cloud-ms-web-driver` | `/driver/**` | `lb://chain-cloud-ms-web-driver` | `DriverToken`（已启用） | 司机端聚合服务 |
| `chain-cloud-ms-web-customer` | `/customer/**` | `lb://chain-cloud-ms-web-customer` | `CustomerToken`（已启用） | 用户端聚合服务 |
| `chain-cloud-ms-trade` | `/trade/notify/**` | `lb://chain-cloud-ms-trade` | 无 | 第三方支付异步回调 |

---

## 三、Token 校验与鉴权机制

### 3.1 鉴权执行流程

```mermaid
flowchart LR
    A[客户端请求] --> B{命中 cc.noAuthPaths 白名单?}
    B -- 是 --> F[直接放行转发]
    B -- 否 --> C["从 Header 读取 Token（Authorization / access_token）"]
    C --> D{Token 非空且公钥验签通过?}
    D -- 否 --> E1[返回 401 Unauthorized]
    D -- 是 --> G{端侧角色鉴权 auth 通过?}
    G -- 否 --> E2[返回 400 Bad Request]
    G -- 是 --> H[注入 userInfo Base64 与 token 请求头]
    H --> F
```

### 3.2 核心组件说明

| 组件 | 说明 |
|---|---|
| `TokenGatewayFilter` | 通用网关过滤器（`order = Integer.MIN_VALUE`），串联白名单放行、Token 提取、验签、鉴权与请求头透传。 |
| `AuthFilter` | 端侧鉴权回调接口，定义 `check(token)`、`auth(token, authUserInfo, path)` 与 `tokenHeaderName()`（默认 `Authorization`）。 |
| `ManagerTokenGatewayFilterFactory` | 管理端过滤器：通过 `TokenCheckService.parserToken(token)` 验签；若为超级管理员直接放行，否则校验用户角色与 `role.manager` 存在交集。 |
| `CourierTokenGatewayFilterFactory` | 快递员端过滤器：通过 `TokenCheckService.parserToken(token)` 验签，校验用户角色与 `role.courier` 存在交集。 |
| `DriverTokenGatewayFilterFactory` | 司机端过滤器：通过 `TokenCheckService.parserToken(token)` 验签，校验用户角色与 `role.driver` 存在交集。 |
| `CustomerTokenGatewayFilterFactory` | 用户端过滤器：从 `access_token` 请求头提取令牌，通过 `JwtUtils.checkToken` 使用 Nacos 配置的 RSA 公钥（`cc.jwt.publicKey`）验签并解析 `userId`，不调用权限管家且直接跳过角色鉴权。 |

### 3.3 请求头约定

- **前端传入**：
  - 管理端、快递员端、司机端在 HTTP Header 中携带 `Authorization: <token>`。
  - 用户端采用双 Token（`access_token` / `refresh_token`），业务请求在 HTTP Header 中携带 `access_token: <access_token>`。
- **网关向下游透传**：
  - `X-Request-From: chain-cloud-gateway`（路由过滤器注入）
  - `userInfo`: `AuthUserInfoDTO` 的 JSON 经 Base64 编码后的字符串（避免中文用户名在 HTTP Header 中乱码，下游由 `UserInterceptor` 自动解码并写入 `UserThreadLocal`）
  - `token`: 原始 Token 字符串（下游由 `TokenInterceptor` 构造 `AuthTemplate` 并写入 `AuthTemplateThreadLocal`）

---

## 四、关键配置说明

### 4.1 权限系统与公钥配置

- 权限系统公钥路径：`src/main/resources/auth/pub.key`（由 `itcast.authority.public-key-file` 指定），用于管理端/快递员端/司机端 `TokenCheckService` 本地无状态验签。
- 用户端 RSA 公钥配置（来源于 Nacos）：
  - `cc.jwt.publicKey`：用户端 JWT 验签所使用的 RSA 公钥（由 `JwtProperties` 绑定），用于 `CustomerTokenGatewayFilterFactory` 校验 `access_token`。
- 角色 ID 配置（来源于 Nacos）：
  - `role.manager`：允许访问管理端的角色 ID 列表（支持逗号分隔多个 ID）
  - `role.courier`：允许访问快递员端的角色 ID
  - `role.driver`：允许访问司机端的角色 ID

### 4.2 白名单路径（`cc.noAuthPaths`）

白名单采用前缀匹配（`StrUtil.startWithAny`），登录、验证码及 Swagger 文档接口默认放行，例如：
- 管理端：`/manager/login`、`/manager/captcha`、`/manager/doc.html` 等
- 快递员端：`/courier/login/account`、`/courier/doc.html` 等
- 司机端：`/driver/login/account`、`/driver/doc.html` 等
- 用户端：`/customer/user/login`、`/customer/user/refresh` 等

---

## 五、常见状态码排查

| HTTP 状态码 | 触发位置 | 常见原因 |
|---|---|---|
| `401 Unauthorized` | 网关 `TokenGatewayFilter` | 请求未携带 `Authorization`（用户端为 `access_token`）请求头，或 Token 无效/已过期/验签失败。 |
| `400 Bad Request` | 网关 `TokenGatewayFilter` | Token 合法，但当前账号不具备目标端对应的角色权限（如用司机账号访问管理端接口），或权限中心查询角色失败。 |
| `403 Forbidden` | 下游微服务 `UserInterceptor` / `TokenInterceptor` | 绕过网关直接调用微服务（缺少 `X-Request-From`），或网关路由未启用对应 `*Token` 过滤器导致下游缺少 `userInfo` / `token` 请求头。 |

---

## 六、启动方式

1. 确保 Nacos（`192.168.150.101:8848`）及权限中心服务已正常启动，且 Nacos 中已配置 `authority.*` 与 `role.*`。
2. 运行主类 `com.itheima.GatewayApplication`，服务默认监听 `9527` 端口。
