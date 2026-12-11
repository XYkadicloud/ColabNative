# debug 签名文件

`debug.keystore` 是构建 `dist/` 里那个 APK 用的调试签名，密码是 Android 工具链的默认值：

| 项 | 值 |
|---|---|
| storePassword | `android` |
| keyAlias | `androiddebugkey` |
| keyPassword | `android` |
| SHA-1 | `4D:42:83:D2:67:28:42:A2:37:D1:9F:1E:21:1A:F8:06:AE:1C:FB:5E` |

把它放进仓库是为了让**任何机器 / CI 构建出来的包签名一致**：Google OAuth 的 Android 客户端要绑定
「包名 + SHA-1」，签名一变就得回控制台重填。用这个文件构建，SHA-1 永远是上面那串，
`dev.colabnative` 只需要登记一次。

> ⚠️ 这是**调试**签名，只适合自己装、自己用。要上架或分发正式版，请自己生成一个 release keystore，
> 并且不要提交到公开仓库。
