# MqPay Android · 免签支付监控 App（收款通知监听上报）

**MqPay Android** 是免签支付体系的 **收款监控端**：在本人授权设备上监听 **微信 / 支付宝 / 数字人民币** 等收款通知，签名后上报到 MqPay 自建 API 或 Cloudflare Worker 网关，并维持心跳与本地时间线，完成「个人收款码 → 订单自动匹配」。

> MqPay 非官方支付接口；仅限授权设备；请合法合规自用，风险自担。本工具不提供官方商户收款能力（无退款/分账/监管对账）。

## 适用场景

| 需求 | 本仓作用 |
|---|---|
| 个人码免签支付到账检测 | 读系统收款通知，推送到服务端匹配订单 |
| 微信支付宝数字人民币三通道 | 按服务端下发的包名 / 关键词规则识别 |
| 搭配自建后端或 CF 边缘网关 | 对接 [`mqpay-api`](https://github.com/cloudwebsite/mqpay-api) 或 [`mqpay-cf-worker`](https://github.com/cloudwebsite/mqpay-cf-worker) |
| 保活与排障 | 心跳、本地时间线、电池白名单引导 |

## 构建

需 JDK 17 + Android SDK。

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Release 签名用环境变量或根目录 `keystore.properties`（勿提交证书 / jks）：

| 变量 / 属性 | 说明 |
|---|---|
| `MQPAY_STORE_FILE` / `storeFile` | 密钥库路径，默认 `mqpay-release.jks` |
| `MQPAY_STORE_PASSWORD` / `storePassword` | 库密码 |
| `MQPAY_KEY_ALIAS` / `keyAlias` | 别名，默认 `mqpay` |
| `MQPAY_KEY_PASSWORD` / `keyPassword` | 密钥密码 |

CI：仅推送 `v*` tag 触发 Build，并**强制**打 **release** APK。仓库 Actions Secrets 必须配置：

| Secret | 说明 |
|---|---|
| `MQPAY_KEYSTORE_BASE64` | `base64 -w0 mqpay-release.jks` 整段 |
| `MQPAY_STORE_PASSWORD` | 库密码 |
| `MQPAY_KEY_ALIAS` | 别名（通常 `mqpay`） |
| `MQPAY_KEY_PASSWORD` | 密钥密码 |

缺任一 Secret 时 job **失败**（不再静默产出 debug，避免污染 Release / `latest.json`）。

## 使用步骤

1. 安装 APK，开启 **通知使用权** 与电池白名单  
2. 在 API / CF 后台创建设备后 **扫码绑定**  
3. 小额收款验收：App 时间线有记录，且服务端订单变为已支付  

`applicationId`：`com.mqpay.monitor`

## 关键词（便于检索）

免签支付监控 App、微信收款通知监听、支付宝到账推送、数字人民币钱包监听、个人收款码自动入账、MqPay Android 绑定设备。

## 赞赏支持

如果项目对你有帮助，欢迎微信扫码赞赏（自愿，不影响功能使用）。

<p align="center">
  <img src="./赞赏码.png" alt="微信赞赏码" width="240" />
</p>

## Issues

使用中遇到问题、绑定失败或功能建议，请到本仓开 [Issues](https://github.com/cloudwebsite/mqpay-android/issues)：

- 尽量写清系统版本、App 版本、复现步骤（勿贴通讯密钥 / 扫码配置原文）
- 提问前可先搜是否已有同类 Issue
