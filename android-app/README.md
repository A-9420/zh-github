# 码仓 · 安卓客户端

把 `zh-github.html` 直接打包成安卓 App，界面与网页版完全一致，装上就能用。

## 为什么要套一层本地 HTTP 服务

网页版依赖 `IndexedDB`（存文件）和 `crypto.subtle`（算 SHA-256），这两者在 `file://` 页面里会被浏览器禁用。所以 App 启动时会在 `127.0.0.1` 上起一个只监听本机的极简静态服务，把 `assets/` 里的单页应用通过 `http://127.0.0.1:<端口>/index.html` 加载进来——`127.0.0.1` 属于安全上下文，两个能力都能用。

## 结构

```
android-app/
├── AndroidManifest.xml          # 包名 com.macang.app，minSdk 24 / targetSdk 34，应用名「码仓」
├── src/com/macang/app/
│   └── MainActivity.java        # WebView 容器 + 内置静态服务 + 文件保存桥接
├── res/values/strings.xml       # 应用名
├── res/mipmap-*/ic_launcher.png # 启动图标（渐变圆角底 + 白色「码」字）
└── assets/
    ├── index.html               # 就是根目录的 zh-github.html
    └── bridge.js                # 下载桥接：把 blob 分片交给 Java 写文件
```

## 下载是怎么落盘的

网页里所有下载都走全局函数 `download(blob, name)`。App 在页面加载完成后注入 `bridge.js`，用它替换掉这个函数：

1. `AndroidBridge.beginSave(name, mime)` — Java 侧创建文件（Android 10+ 走 MediaStore 写入「下载/码仓」，更低版本走公共下载目录，失败再回退到应用私有目录）
2. `AndroidBridge.writeChunk(base64)` — 按 512 KB 分片传输，避免把几十兆的 APK 整个塞进一个 Base64 字符串导致内存爆掉
3. `AndroidBridge.finishSave()` — 关闭文件并返回真实保存路径，页面上用中文提示告知用户

因为只是运行时注入，`zh-github.html` 本身不需要为安卓做任何改动，网页版与 App 共用同一份代码。

## 构建

```bash
bash <apk-build-script>/scripts/build-apk.sh ./android-app -o ./码仓-v1.0.0.apk --min-api 24 --target 34
```

产物校验：

```bash
aapt2 dump badging 码仓-v1.0.0.apk   # 包名、版本、SDK、权限、应用名
apksigner verify --print-certs 码仓-v1.0.0.apk
```

## 图标

`res/mipmap-*/ic_launcher.png` 用 Pillow 生成（渐变圆角底 + 白色「码」字），换图标改颜色或换字即可：

```python
from PIL import Image, ImageDraw, ImageFont
S = 1024
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
grad = Image.new("RGB", (S, S)); d = ImageDraw.Draw(grad)
c1, c2 = (9, 105, 218), (130, 80, 223)
for y in range(S):
    t = y / (S - 1)
    d.line([(0, y), (S, y)], fill=tuple(int(a + (b - a) * t) for a, b in zip(c1, c2)))
mask = Image.new("L", (S, S), 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.22), fill=255)
img.paste(grad, (0, 0), mask)
dr = ImageDraw.Draw(img)
f = ImageFont.truetype("/usr/share/fonts/opentype/noto/NotoSansCJK-Black.ttc", int(S * 0.62))
bb = dr.textbbox((0, 0), "码", font=f)
dr.text(((S - (bb[2] - bb[0])) / 2 - bb[0], (S - (bb[3] - bb[1])) / 2 - bb[1]), "码", font=f, fill="white")
for dens, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72), ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144), ("mipmap-xxxhdpi", 192)]:
    img.resize((size, size), Image.LANCZOS).save(f"res/{dens}/ic_launcher.png")
```

> 图标 PNG 为二进制文件，请自行生成后放入 `res/mipmap-*`，命令同上。

## 已知限制

- 打包下载 ZIP 依赖 CDN 上的 JSZip，首次使用需要联网；离线时会有中文提示。
- 数据存在 WebView 的本地存储里，卸载 App 会一并清除，重要文件请先导出。
- 目前用调试证书签名，仅供自用与内部安装；上架应用商店需要换成正式 keystore。
- 安装新版前建议先卸载旧版并清理数据，避免签名与数据冲突。
